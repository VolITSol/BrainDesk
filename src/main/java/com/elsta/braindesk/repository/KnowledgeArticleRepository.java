package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KnowledgeArticle;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.*;
import java.util.stream.Collectors;

@ApplicationScoped
public class KnowledgeArticleRepository implements PanacheRepository<KnowledgeArticle> {

    /** Words that carry no meaning for search (German + common filler). */
    private static final Set<String> STOP_WORDS = Set.of(
            "der", "die", "das", "und", "oder", "ich", "mein", "meine", "ist", "nicht", "geht", "ein", "eine",
            "einen", "mit", "von", "zu", "im", "in", "am", "auf", "bei", "es", "kann", "keine", "kein", "wir",
            "sich", "wie", "was", "habe", "hat", "mehr", "immer", "schon", "noch", "bitte", "hallo", "für",
            "dass", "den", "dem", "des", "aber", "auch", "so", "sehr", "mir", "mich");

    /**
     * Full text search using PostgreSQL tsvector (weighted title/tags/summary/content) with prefix matching.
     *
     * @param matchAll true = all terms must match (search box), false = any term (smart deflection)
     */
    @SuppressWarnings("unchecked")
    public List<KnowledgeArticle> search(String query, KbCategory category, boolean matchAll, int limit) {
        List<String> terms = tokenize(query);
        if (terms.isEmpty()) {
            return category == null ? popular(limit) : byCategory(category);
        }
        String tsQuery = terms.stream().map(t -> t + ":*").collect(Collectors.joining(matchAll ? " & " : " | "));
        String likePattern = "%" + String.join(" ", terms) + "%";

        StringBuilder sql = new StringBuilder("""
                SELECT a.* FROM knowledge_article a
                WHERE (a.search_vector @@ to_tsquery('german', :q)
                       OR a.search_vector @@ to_tsquery('simple', :q)
                       OR lower(a.title) LIKE :like)
                """);
        if (category != null) {
            sql.append(" AND a.category = :category");
        }
        sql.append("""
                 ORDER BY ts_rank(a.search_vector, to_tsquery('german', :q))
                        + ts_rank(a.search_vector, to_tsquery('simple', :q)) DESC,
                          a.view_count DESC
                 LIMIT :limit
                """);
        var q = getEntityManager().createNativeQuery(sql.toString(), KnowledgeArticle.class)
                .setParameter("q", tsQuery)
                .setParameter("like", likePattern)
                .setParameter("limit", limit);
        if (category != null) {
            q.setParameter("category", category.name());
        }
        return q.getResultList();
    }

    public List<KnowledgeArticle> popular(int limit) {
        return find("order by viewCount desc").page(0, limit).list();
    }

    public List<KnowledgeArticle> byCategory(KbCategory category) {
        return list("category = ?1 order by viewCount desc", category);
    }

    public Map<KbCategory, Long> countByCategory() {
        Map<KbCategory, Long> counts = new EnumMap<>(KbCategory.class);
        for (KbCategory c : KbCategory.values()) {
            counts.put(c, 0L);
        }
        getEntityManager()
                .createQuery("select a.category, count(a) from KnowledgeArticle a group by a.category", Object[].class)
                .getResultList()
                .forEach(row -> counts.put((KbCategory) row[0], (Long) row[1]));
        return counts;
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
