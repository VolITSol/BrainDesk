package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.knowledge.ArticleHealthService;
import com.elsta.braindesk.knowledge.KnowledgeIndexer;
import com.elsta.braindesk.knowledge.SemanticSearch;
import com.elsta.braindesk.repository.KnowledgeArticleRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import org.jboss.logging.Logger;

import java.time.LocalDateTime;
import java.util.*;

@ApplicationScoped
public class KnowledgeService {

    private static final Logger LOG = Logger.getLogger(KnowledgeService.class);

    @Inject
    KnowledgeArticleRepository articles;

    @Inject
    SemanticSearch semantic;

    @Inject
    KnowledgeIndexer indexer;

    @Inject
    ArticleHealthService health;

    /**
     * Hybrid search: PostgreSQL full text (exact words, German stemming) merged with semantic search
     * (meaning, works across languages) via reciprocal rank fusion.
     */
    public List<KnowledgeArticle> search(String q, KbCategory category) {
        List<KnowledgeArticle> fullText = articles.search(q, category, true, 20);
        if (q == null || q.isBlank()) {
            return fullText;
        }
        return merge(fullText, semanticArticles(q, 20, category), 20);
    }

    /** Smart deflection: finds articles that might solve the problem the user is currently typing. */
    public List<KnowledgeArticle> suggest(String title, String description) {
        String text = ((title == null ? "" : title) + " " + (description == null ? "" : description)).trim();
        if (text.length() < 4) {
            return List.of();
        }
        return merge(articles.search(text, null, false, 3), semanticArticles(text, 3, null), 3);
    }

    public List<KnowledgeArticle> popular(int limit) {
        return articles.popular(limit);
    }

    public Map<KbCategory, Long> categoryCounts() {
        return articles.countByCategory();
    }

    public KnowledgeArticle get(Long id) {
        KnowledgeArticle a = articles.findById(id);
        if (a == null) {
            throw new NotFoundException(I18n.t("error.article.notFound"));
        }
        return a;
    }

    @Transactional
    public KnowledgeArticle view(Long id, AppUser reader) {
        KnowledgeArticle a = get(id);
        articles.incrementViews(id);
        a.viewCount++;
        health.recordView(id, reader);
        return a;
    }

    @Transactional
    public int markHelpful(Long id) {
        articles.incrementHelpful(id);
        KnowledgeArticle a = get(id);
        articles.getEntityManager().refresh(a);
        return a.helpfulCount;
    }

    public List<KnowledgeArticle> related(KnowledgeArticle a) {
        return articles.byCategory(a.category).stream().filter(o -> !o.id.equals(a.id)).limit(3).toList();
    }

    /** Creates (id == null) or updates an article; editing counts as review. */
    @Transactional
    public KnowledgeArticle save(Long id, String title, KbCategory category, String summary, String content, String tags) {
        KnowledgeArticle a = id == null ? new KnowledgeArticle() : get(id);
        com.elsta.braindesk.knowledge.ArticleEditing.apply(a, title, category, summary, content, tags);
        a.reviewedAt = LocalDateTime.now();
        a.needsReview = false;
        a.reviewReason = null;
        if (id == null) {
            articles.persist(a);
        }
        indexer.indexArticle(a, true);
        health.evaluate(a);
        return a;
    }

    // ------------------------------------------------------------------ helpers

    private List<KnowledgeArticle> semanticArticles(String text, int limit, KbCategory category) {
        try {
            List<KnowledgeArticle> result = new ArrayList<>();
            for (Long id : semantic.articlesForQuery(text, limit)) {
                KnowledgeArticle a = articles.findById(id);
                if (a != null && (category == null || a.category == category)) {
                    result.add(a);
                }
            }
            return result;
        } catch (RuntimeException e) {
            LOG.warn("Semantic search failed – using full text results only", e);
            return List.of();
        }
    }

    /** Reciprocal rank fusion of two ranked lists. */
    static List<KnowledgeArticle> merge(List<KnowledgeArticle> a, List<KnowledgeArticle> b, int limit) {
        Map<Long, KnowledgeArticle> byId = new HashMap<>();
        Map<Long, Double> score = new HashMap<>();
        for (List<KnowledgeArticle> list : List.of(a, b)) {
            for (int i = 0; i < list.size(); i++) {
                KnowledgeArticle x = list.get(i);
                byId.put(x.id, x);
                score.merge(x.id, 1.0 / (60 + i), Double::sum);
            }
        }
        return score.entrySet().stream()
                .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
                .limit(limit)
                .map(e -> byId.get(e.getKey()))
                .toList();
    }
}
