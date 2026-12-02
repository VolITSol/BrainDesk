package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.knowledge.ArticleEditing;
import com.elsta.braindesk.knowledge.ArticleForm;
import com.elsta.braindesk.knowledge.ArticleHealthService;
import com.elsta.braindesk.knowledge.SemanticSearch;
import com.elsta.braindesk.repository.KnowledgeArticleRepository;
import com.elsta.braindesk.repository.KnowledgeArticleRepository.Scope;
import com.elsta.braindesk.security.Viewer;
import com.elsta.braindesk.security.VisibilityFilter;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import org.jboss.logging.Logger;

import java.util.*;

/** Searching, reading and saving articles. Every method that returns articles to a person takes their filter. */
@ApplicationScoped
public class KnowledgeService {

    private static final Logger LOG = Logger.getLogger(KnowledgeService.class);

    @Inject
    KnowledgeArticleRepository articles;

    @Inject
    SemanticSearch semantic;

    @Inject
    ArticleHealthService health;

    @Inject
    ArticleEditing editing;

    /**
     * Hybrid search: PostgreSQL full text (exact words, German stemming) merged with semantic search
     * (meaning, works across languages) via reciprocal rank fusion.
     */
    public List<KnowledgeArticle> search(String q, Scope scope, VisibilityFilter f) {
        List<KnowledgeArticle> fullText = articles.search(q, scope, f, true, 20);
        if (q == null || q.isBlank()) {
            return fullText;
        }
        return merge(fullText, semanticArticles(q, 20, scope, f), 20);
    }

    /** Smart deflection: finds articles that might solve the problem the user is currently typing. */
    public List<KnowledgeArticle> suggest(String title, String description, VisibilityFilter f) {
        String text = ((title == null ? "" : title) + " " + (description == null ? "" : description)).trim();
        if (text.length() < 4) {
            return List.of();
        }
        return merge(articles.search(text, Scope.ALL, f, false, 3), semanticArticles(text, 3, Scope.ALL, f), 3);
    }

    public List<KnowledgeArticle> popular(VisibilityFilter f, int limit) {
        return articles.listVisible(Scope.ALL, f, limit);
    }

    public Map<Long, Long> spaceCounts(VisibilityFilter f) {
        return articles.countBySpace(f);
    }

    public Map<Long, Long> categoryCounts(long spaceId, VisibilityFilter f) {
        return articles.countByCategory(spaceId, f);
    }

    /** Loads an article without a permission check – callers check with {@code SpaceAccess}. */
    public KnowledgeArticle get(Long id) {
        KnowledgeArticle a = id == null ? null : articles.findById(id);
        if (a == null) {
            throw new NotFoundException(I18n.t("error.article.notFound"));
        }
        return a;
    }

    @Transactional
    public KnowledgeArticle view(KnowledgeArticle a, AppUser reader) {
        articles.incrementViews(a.id);
        a.viewCount++;
        health.recordView(a.id, reader);
        return a;
    }

    @Transactional
    public int markHelpful(Long id) {
        articles.incrementHelpful(id);
        KnowledgeArticle a = get(id);
        articles.getEntityManager().refresh(a);
        return a.helpfulCount;
    }

    public List<KnowledgeArticle> related(KnowledgeArticle a, VisibilityFilter f) {
        return articles.listVisible(new Scope(a.space.id, List.of(a.category.id)), f, 4).stream()
                .filter(o -> !o.id.equals(a.id)).limit(3).toList();
    }

    /** Creates (form.id == null) or updates an article; editing counts as review. */
    @Transactional
    public KnowledgeArticle save(ArticleForm form, Viewer viewer) {
        KnowledgeArticle a = form.id() == null ? new KnowledgeArticle() : get(form.id());
        editing.apply(a, form, viewer);
        health.evaluate(a);
        return a;
    }

    // ------------------------------------------------------------------ helpers

    private List<KnowledgeArticle> semanticArticles(String text, int limit, Scope scope, VisibilityFilter f) {
        try {
            List<KnowledgeArticle> result = new ArrayList<>();
            for (Long id : semantic.articlesForQuery(text, limit * (scope.spaceId() == null ? 1 : 3), f)) {
                KnowledgeArticle a = articles.findById(id);
                if (a != null && inScope(a, scope)) {
                    result.add(a);
                }
            }
            return result.stream().limit(limit).toList();
        } catch (RuntimeException e) {
            LOG.warn("Semantic search failed – using full text results only", e);
            return List.of();
        }
    }

    private static boolean inScope(KnowledgeArticle a, Scope s) {
        return (s.spaceId() == null || s.spaceId().equals(a.space.id))
                && (s.categoryIds() == null || s.categoryIds().isEmpty() || s.categoryIds().contains(a.category.id));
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
