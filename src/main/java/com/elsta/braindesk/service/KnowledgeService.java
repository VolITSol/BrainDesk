package com.elsta.braindesk.service;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.entity.KbCategory;
import com.elsta.braindesk.entity.KnowledgeArticle;
import com.elsta.braindesk.repository.KnowledgeArticleRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;

import java.util.List;
import java.util.Map;

@ApplicationScoped
public class KnowledgeService {

    @Inject
    KnowledgeArticleRepository articles;

    public List<KnowledgeArticle> search(String q, KbCategory category) {
        return articles.search(q, category, true, 20);
    }

    /** Smart deflection: finds articles that might solve the problem the user is currently typing. */
    public List<KnowledgeArticle> suggest(String title, String description) {
        String text = ((title == null ? "" : title) + " " + (description == null ? "" : description)).trim();
        if (text.length() < 4) {
            return List.of();
        }
        return articles.search(text, null, false, 3);
    }

    public List<KnowledgeArticle> popular(int limit) {
        return articles.popular(limit);
    }

    public Map<KbCategory, Long> categoryCounts() {
        return articles.countByCategory();
    }

    @Transactional
    public KnowledgeArticle view(Long id) {
        KnowledgeArticle a = articles.findById(id);
        if (a == null) {
            throw new NotFoundException(I18n.t("error.article.notFound"));
        }
        articles.incrementViews(id);
        a.viewCount++;
        return a;
    }

    @Transactional
    public int markHelpful(Long id) {
        articles.incrementHelpful(id);
        KnowledgeArticle a = articles.findById(id);
        if (a == null) {
            throw new NotFoundException(I18n.t("error.article.notFound"));
        }
        articles.getEntityManager().refresh(a);
        return a.helpfulCount;
    }

    public List<KnowledgeArticle> related(KnowledgeArticle a) {
        return articles.byCategory(a.category).stream().filter(o -> !o.id.equals(a.id)).limit(3).toList();
    }
}
