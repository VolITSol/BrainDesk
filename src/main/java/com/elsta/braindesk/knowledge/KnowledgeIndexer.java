package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.entity.Ticket;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Keeps the vector index up to date: knowledge articles are split into sections ({@code kb_chunk}),
 * tickets get one embedding of title + description ({@code ticket_embedding}).
 * Missing / outdated entries are filled in the background after startup.
 */
@ApplicationScoped
public class KnowledgeIndexer {

    private static final Logger LOG = Logger.getLogger(KnowledgeIndexer.class);
    private static final int MAX_CHUNK = 900;

    @Inject
    EntityManager em;

    @Inject
    EmbeddingService embeddings;

    @Inject
    ManagedExecutor executor;

    public record Chunk(String heading, String content) {
    }

    void onStart(@Observes StartupEvent ev) {
        executor.runAsync(this::indexAll);
    }

    /** Indexes everything that is missing or outdated (idempotent). */
    public void indexAll() {
        try {
            if (!embeddings.isAvailable()) {
                return;
            }
            long start = System.currentTimeMillis();
            List<Long> articleIds = QuarkusTransaction.requiringNew().call(() ->
                    em.createQuery("select a.id from KnowledgeArticle a order by a.id", Long.class).getResultList());
            int articles = 0;
            for (Long id : articleIds) {
                if (QuarkusTransaction.requiringNew().call(() -> indexArticle(em.find(KnowledgeArticle.class, id), false))) {
                    articles++;
                }
            }
            @SuppressWarnings("unchecked")
            List<Number> ticketIds = QuarkusTransaction.requiringNew().call(() -> em.createNativeQuery(
                    "select t.id from ticket t left join ticket_embedding e on e.ticket_id = t.id "
                            + "where e.ticket_id is null order by t.id").getResultList());
            for (Number id : ticketIds) {
                QuarkusTransaction.requiringNew().run(() -> indexTicket(em.find(Ticket.class, id.longValue())));
            }
            LOG.infof("Knowledge index ready: %d article(s) and %d ticket(s) (re)indexed in %d ms",
                    articles, ticketIds.size(), System.currentTimeMillis() - start);
        } catch (RuntimeException e) {
            LOG.warn("Background indexing failed", e);
        }
    }

    /**
     * (Re)builds the sections of an article. Must run inside a transaction.
     *
     * @return true if the article was (re)indexed
     */
    public boolean indexArticle(KnowledgeArticle a, boolean force) {
        if (a == null || !embeddings.isAvailable()) {
            return false;
        }
        String hash = hash(a.title + "\n" + a.summary + "\n" + a.tags + "\n" + a.contentMarkdown);
        if (!force && hash.equals(a.indexedHash)) {
            return false;
        }
        em.createNativeQuery("delete from kb_chunk where article_id = :id").setParameter("id", a.id).executeUpdate();
        List<Chunk> chunks = chunk(a);
        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            String text = a.title + (c.heading() == null ? "" : " – " + c.heading()) + "\n" + c.content();
            em.createNativeQuery("insert into kb_chunk (article_id, position, heading, content, embedding) "
                            + "values (:a, :p, :h, :c, cast(:v as vector))")
                    .setParameter("a", a.id)
                    .setParameter("p", i)
                    .setParameter("h", c.heading())
                    .setParameter("c", c.content())
                    .setParameter("v", EmbeddingService.toSql(embeddings.passage(text)))
                    .executeUpdate();
        }
        a.indexedHash = hash;
        return true;
    }

    /** Stores / replaces the embedding of a ticket. Must run inside a transaction. */
    public void indexTicket(Ticket t) {
        if (t == null || !embeddings.isAvailable()) {
            return;
        }
        String v = EmbeddingService.toSql(embeddings.passage(ticketText(t)));
        em.createNativeQuery("insert into ticket_embedding (ticket_id, embedding, updated_at) "
                        + "values (:id, cast(:v as vector), now()) "
                        + "on conflict (ticket_id) do update set embedding = excluded.embedding, updated_at = now()")
                .setParameter("id", t.id)
                .setParameter("v", v)
                .executeUpdate();
    }

    public static String ticketText(Ticket t) {
        return (t.title == null ? "" : t.title) + "\n" + (t.description == null ? "" : t.description);
    }

    /**
     * Splits the article at Markdown headings; long sections are split at paragraphs.
     * The summary is prepended to the first section so the intro is findable, too.
     */
    static List<Chunk> chunk(KnowledgeArticle a) {
        List<Chunk> sections = new ArrayList<>();
        String heading = null;
        StringBuilder body = new StringBuilder(a.summary == null ? "" : a.summary.trim() + "\n\n");
        for (String line : (a.contentMarkdown == null ? "" : a.contentMarkdown).split("\\R")) {
            if (line.matches("^#{1,4}\\s+.*")) {
                addSection(sections, heading, body.toString());
                heading = line.replaceFirst("^#{1,4}\\s+", "").trim();
                body.setLength(0);
            } else {
                body.append(line).append('\n');
            }
        }
        addSection(sections, heading, body.toString());
        if (sections.isEmpty()) {
            sections.add(new Chunk(null, a.title));
        }
        return sections;
    }

    private static void addSection(List<Chunk> out, String heading, String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return;
        }
        if (t.length() <= MAX_CHUNK) {
            out.add(new Chunk(heading, t));
            return;
        }
        StringBuilder part = new StringBuilder();
        for (String para : t.split("\\n\\s*\\n")) {
            if (part.length() > 0 && part.length() + para.length() > MAX_CHUNK) {
                out.add(new Chunk(heading, part.toString().trim()));
                part.setLength(0);
            }
            part.append(para).append("\n\n");
        }
        if (!part.toString().isBlank()) {
            out.add(new Chunk(heading, part.toString().trim()));
        }
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
