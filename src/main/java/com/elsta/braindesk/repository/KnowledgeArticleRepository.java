package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.security.VisibilityFilter;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.Query;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Article queries. Everything that lists articles to a person takes a {@link VisibilityFilter} – there is no
 * unfiltered list method on purpose.
 */
@ApplicationScoped
public class KnowledgeArticleRepository implements PanacheRepository<KnowledgeArticle> {

    /** Words that carry no meaning for search (German + common filler). */
    private static final Set<String> STOP_WORDS = Set.of(
            "der", "die", "das", "und", "oder", "ich", "mein", "meine", "ist", "nicht", "geht", "ein", "eine",
            "einen", "mit", "von", "zu", "im", "in", "am", "auf", "bei", "es", "kann", "keine", "kein", "wir",
            "sich", "wie", "was", "habe", "hat", "mehr", "immer", "schon", "noch", "bitte", "hallo", "für",
            "dass", "den", "dem", "des", "aber", "auch", "so", "sehr", "mir", "mich");

    /**
     * Where to search: a space and optionally a set of categories (a category plus its subcategories).
     * Both null = everywhere.
     */
    public record Scope(Long spaceId, Collection<Long> categoryIds) {
        public static final Scope ALL = new Scope(null, null);

        String sql(String a) {
            StringBuilder sb = new StringBuilder();
            if (spaceId != null) {
                sb.append(" AND ").append(a).append(".space_id = :scope_space");
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                sb.append(" AND ").append(a).append(".category_id IN (:scope_cats)");
            }
            return sb.toString();
        }

        void bind(Query q) {
            if (spaceId != null) {
                q.setParameter("scope_space", spaceId);
            }
            if (categoryIds != null && !categoryIds.isEmpty()) {
                q.setParameter("scope_cats", categoryIds);
            }
        }
    }

    /**
     * Full text search using PostgreSQL tsvector (weighted title/tags/summary/content) with prefix matching.
     *
     * @param matchAll true = all terms must match (search box), false = any term (smart deflection)
     */
    @SuppressWarnings("unchecked")
    public List<KnowledgeArticle> search(String query, Scope scope, VisibilityFilter f, boolean matchAll, int limit) {
        List<String> terms = tokenize(query);
        if (terms.isEmpty()) {
            return listVisible(scope, f, limit);
        }
        String tsQuery = terms.stream().map(t -> t + ":*").collect(Collectors.joining(matchAll ? " & " : " | "));
        String likePattern = "%" + String.join(" ", terms) + "%";
        String sql = """
                SELECT a.* FROM knowledge_article a
                WHERE (a.search_vector @@ to_tsquery('german', :q)
                       OR a.search_vector @@ to_tsquery('simple', :q)
                       OR lower(a.title) LIKE :like)
                """ + scope.sql("a") + " AND " + f.where("a") + """
                 ORDER BY ts_rank(a.search_vector, to_tsquery('german', :q))
                        + ts_rank(a.search_vector, to_tsquery('simple', :q)) DESC,
                          a.view_count DESC
                 LIMIT :limit
                """;
        Query q = getEntityManager().createNativeQuery(sql, KnowledgeArticle.class)
                .setParameter("q", tsQuery)
                .setParameter("like", likePattern)
                .setParameter("limit", limit);
        scope.bind(q);
        f.bind(q);
        return q.getResultList();
    }

    /** Visible articles in a scope, most read first. */
    @SuppressWarnings("unchecked")
    public List<KnowledgeArticle> listVisible(Scope scope, VisibilityFilter f, int limit) {
        Query q = getEntityManager().createNativeQuery("SELECT a.* FROM knowledge_article a WHERE "
                        + f.where("a") + scope.sql("a") + " ORDER BY a.view_count DESC, a.title LIMIT :limit",
                KnowledgeArticle.class).setParameter("limit", limit);
        scope.bind(q);
        f.bind(q);
        return q.getResultList();
    }

    /** Ids of the visible articles among {@code ids} (re-check for results that came from elsewhere). */
    @SuppressWarnings("unchecked")
    public Set<Long> visibleIds(Collection<Long> ids, VisibilityFilter f) {
        if (ids.isEmpty()) {
            return Set.of();
        }
        Query q = getEntityManager().createNativeQuery("SELECT a.id FROM knowledge_article a WHERE a.id IN (:ids) AND "
                + f.where("a")).setParameter("ids", ids);
        f.bind(q);
        return ((List<Number>) q.getResultList()).stream().map(Number::longValue).collect(Collectors.toSet());
    }

    /** Number of visible articles per space id. */
    public Map<Long, Long> countBySpace(VisibilityFilter f) {
        return counts("SELECT a.space_id, count(*) FROM knowledge_article a WHERE " + f.where("a")
                + " GROUP BY a.space_id", f, null);
    }

    /** Number of visible articles per category id within a space. */
    public Map<Long, Long> countByCategory(long spaceId, VisibilityFilter f) {
        return counts("SELECT a.category_id, count(*) FROM knowledge_article a WHERE a.space_id = :space AND "
                + f.where("a") + " GROUP BY a.category_id", f, spaceId);
    }

    @SuppressWarnings("unchecked")
    private Map<Long, Long> counts(String sql, VisibilityFilter f, Long spaceId) {
        Query q = getEntityManager().createNativeQuery(sql);
        if (spaceId != null) {
            q.setParameter("space", spaceId);
        }
        f.bind(q);
        Map<Long, Long> out = new HashMap<>();
        for (Object[] row : (List<Object[]>) q.getResultList()) {
            out.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return out;
    }

    public void incrementViews(Long id) {
        update("viewCount = viewCount + 1 where id = ?1", id);
    }

    public void incrementHelpful(Long id) {
        update("helpfulCount = helpfulCount + 1 where id = ?1", id);
    }

    /** Lower-cased, sanitized search terms (only letters/digits), stop words removed. */
    static List<String> tokenize(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return Arrays.stream(query.toLowerCase(Locale.GERMAN).split("[^\\p{L}\\p{N}]+"))
                .filter(t -> t.length() >= 2)
                .filter(t -> !STOP_WORDS.contains(t))
                .distinct()
                .limit(12)
                .toList();
    }
}
