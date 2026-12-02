package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.Visibility;
import com.elsta.braindesk.security.VisibilityFilter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.*;

/**
 * Vector queries on pgvector (cosine distance {@code <=>}).
 * <p>
 * Note on scores: e5 similarities are compressed (unrelated texts still score ~0.80, the same problem in other
 * words ~0.92). Thresholds are therefore combined with the distance to the best hit.
 */
@ApplicationScoped
public class SemanticSearch {

    private static final org.jboss.logging.Logger LOG = org.jboss.logging.Logger.getLogger(SemanticSearch.class);

    @Inject
    EntityManager em;

    @Inject
    EmbeddingService embeddings;

    /** Absolute floor for a query→section similarity. */
    @ConfigProperty(name = "braindesk.semantic.min-similarity", defaultValue = "0.75")
    double minSimilarity;

    /**
     * A hit must stand out from the query's average similarity to all sections by this margin. e5 scores
     * cluster high (0.75–0.85 even for unrelated text, lower for other languages), so a relative measure
     * separates "relevant" from "same domain" far better than a fixed threshold.
     */
    @ConfigProperty(name = "braindesk.semantic.min-margin", defaultValue = "0.045")
    double minMargin;

    /** Hits further than this below the best hit are dropped. */
    @ConfigProperty(name = "braindesk.semantic.max-gap", defaultValue = "0.04")
    double maxGap;

    /** Ticket→ticket similarity from which two tickets count as the same problem. */
    @ConfigProperty(name = "braindesk.semantic.same-problem", defaultValue = "0.90")
    double sameProblem;

    /** @param visibility of the article – confidential sections never go to an external AI service */
    public record ChunkHit(long chunkId, long articleId, String articleTitle, String heading, String content,
                           double similarity, Visibility visibility) {
    }

    public record TicketHit(long ticketId, double similarity) {
    }

    public boolean isAvailable() {
        return embeddings.isAvailable();
    }

    public double sameProblemThreshold() {
        return sameProblem;
    }

    /**
     * Best matching sections the person may read (filtered by score and gap to the best hit).
     * Visibility is applied before ranking, so restricted sections never influence or appear in results.
     */
    public List<ChunkHit> chunksForQuery(String query, int limit, VisibilityFilter f) {
        if (!isAvailable() || query == null || query.isBlank()) {
            return List.of();
        }
        String vector = EmbeddingService.toSql(embeddings.query(query));
        List<ChunkHit> hits = nearestChunks(vector, limit, f);
        if (hits.isEmpty()) {
            return hits;
        }
        double best = hits.get(0).similarity();
        double floor = Math.max(minSimilarity, Math.max(averageSimilarity(vector) + minMargin, best - maxGap));
        if (LOG.isDebugEnabled()) {
            LOG.debugf("query '%s': best %.3f, floor %.3f", query, best, floor);
            hits.forEach(h -> LOG.debugf("  %.3f %s / %s", h.similarity(), h.articleTitle(), h.heading()));
        }
        return hits.stream().filter(h -> h.similarity() >= floor).toList();
    }

    /** Article ids ranked by their best section, for hybrid search. */
    public List<Long> articlesForQuery(String query, int limit, VisibilityFilter f) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (ChunkHit h : chunksForQuery(query, limit * 3, f)) {
            ids.add(h.articleId());
        }
        return ids.stream().limit(limit).toList();
    }

    /**
     * Articles of one space closest to a ticket (best section per article), most similar first. Internal use
     * (review signals, suggestion coverage) – nothing of this is shown to the ticket's creator.
     */
    public List<ChunkHit> articlesForTicket(long ticketId, long spaceId, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                        select distinct on (c.article_id) c.id, c.article_id, a.title, c.heading, c.content,
                               1 - (c.embedding <=> e.embedding) as sim, a.visibility
                        from kb_chunk c
                        join knowledge_article a on a.id = c.article_id
                        join ticket_embedding e on e.ticket_id = :t
                        where a.space_id = :space
                        order by c.article_id, c.embedding <=> e.embedding
                        """)
                .setParameter("t", ticketId)
                .setParameter("space", spaceId)
                .getResultList();
        return rows.stream().map(SemanticSearch::toChunk)
                .sorted(Comparator.comparingDouble(ChunkHit::similarity).reversed())
                .limit(limit)
                .toList();
    }

    /** Other tickets describing the same problem (similarity ≥ same-problem threshold). */
    public List<TicketHit> similarTickets(long ticketId, Collection<String> statuses, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                        select o.ticket_id, 1 - (o.embedding <=> e.embedding) as sim
                        from ticket_embedding e
                        join ticket_embedding o on o.ticket_id <> e.ticket_id
                        join ticket t on t.id = o.ticket_id
                        where e.ticket_id = :t and t.status in (:statuses) and t.type = 'INCIDENT'
                          and 1 - (o.embedding <=> e.embedding) >= :min
                        order by o.embedding <=> e.embedding
                        limit :limit
                        """)
                .setParameter("t", ticketId)
                .setParameter("statuses", statuses)
                .setParameter("min", sameProblem)
                .setParameter("limit", limit)
                .getResultList();
        return rows.stream().map(r -> new TicketHit(((Number) r[0]).longValue(), ((Number) r[1]).doubleValue())).toList();
    }

    /** Similarity of a ticket to an article (best section), or -1 if unknown. */
    public double ticketToArticle(long ticketId, long articleId) {
        @SuppressWarnings("unchecked")
        List<Number> r = em.createNativeQuery("""
                        select max(1 - (c.embedding <=> e.embedding))
                        from kb_chunk c join ticket_embedding e on e.ticket_id = :t
                        where c.article_id = :a
                        """)
                .setParameter("t", ticketId)
                .setParameter("a", articleId)
                .getResultList();
        return r.isEmpty() || r.get(0) == null ? -1 : r.get(0).doubleValue();
    }

    /** Mean similarity of the query to all sections (full scan; fine for a few thousand sections). */
    private double averageSimilarity(String vector) {
        Object avg = em.createNativeQuery("select avg(1 - (embedding <=> cast(:v as vector))) from kb_chunk")
                .setParameter("v", vector).getSingleResult();
        return avg == null ? 0 : ((Number) avg).doubleValue();
    }

    private List<ChunkHit> nearestChunks(String vector, int limit, VisibilityFilter f) {
        jakarta.persistence.Query q = em.createNativeQuery("""
                        select c.id, c.article_id, a.title, c.heading, c.content,
                               1 - (c.embedding <=> cast(:v as vector)) as sim, a.visibility
                        from kb_chunk c join knowledge_article a on a.id = c.article_id
                        where """ + f.where("a") + """

                        order by c.embedding <=> cast(:v as vector)
                        limit :limit
                        """)
                .setParameter("v", vector)
                .setParameter("limit", limit);
        f.bind(q);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        return rows.stream().map(SemanticSearch::toChunk).toList();
    }

    private static ChunkHit toChunk(Object[] r) {
        return new ChunkHit(((Number) r[0]).longValue(), ((Number) r[1]).longValue(), (String) r[2], (String) r[3],
                (String) r[4], ((Number) r[5]).doubleValue(), Visibility.parse((String) r[6]));
    }
}
