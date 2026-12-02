package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.security.Viewer;
import com.elsta.braindesk.service.WorkflowException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.ForbiddenException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Validation, permission check and field mapping shared by "edit article" and "publish suggestion".
 * Must run inside a transaction.
 */
@ApplicationScoped
public class ArticleEditing {

    @Inject
    EntityManager em;

    @Inject
    KnowledgeIndexer indexer;

    /**
     * Applies the form to {@code a} (new or existing), persists it, replaces the access list and re-indexes.
     * The editor needs the editor role in the target space – and, when moving an article, in its old space.
     */
    public KnowledgeArticle apply(KnowledgeArticle a, ArticleForm f, Viewer viewer) {
        if (f.title() == null || f.title().isBlank()) {
            throw new WorkflowException(I18n.t("error.kb.titleMissing"));
        }
        if (f.content() == null || f.content().isBlank()) {
            throw new WorkflowException(I18n.t("error.kb.contentMissing"));
        }
        KbCategory category = f.categoryId() == null ? null : em.find(KbCategory.class, f.categoryId());
        if (category == null || (!category.active && (a.category == null || !category.id.equals(a.category.id)))) {
            throw new WorkflowException(I18n.t("error.kb.categoryMissing"));
        }
        if (!viewer.canEdit(category.space.id) || (a.space != null && !viewer.canEdit(a.space.id))) {
            throw new ForbiddenException(I18n.t("error.space.noEdit"));
        }
        Visibility visibility = f.visibility() == null ? category.space.defaultVisibility : f.visibility();
        List<Location> locations = KnowledgeArticle.parseLocations(
                f.locations() == null ? null : String.join(",", f.locations()));
        if (visibility == Visibility.LOCATION && locations.isEmpty()) {
            throw new WorkflowException(I18n.t("error.kb.locationMissing"));
        }
        AppUser owner = f.ownerId() == null ? null : em.find(AppUser.class, f.ownerId());

        a.title = cut(f.title().trim(), 200);
        a.space = category.space;
        a.category = category;
        a.summary = f.summary() == null || f.summary().isBlank() ? null : cut(f.summary().trim(), 400);
        a.contentMarkdown = f.content().trim();
        a.tags = f.tags() == null || f.tags().isBlank() ? null : cut(f.tags().trim(), 400);
        a.visibility = visibility;
        a.visibleLocations = visibility == Visibility.LOCATION
                ? String.join(",", locations.stream().map(Enum::name).toList()) : null;
        a.owner = owner;
        a.reviewDue = parseDate(f.reviewDue());
        a.updatedAt = LocalDateTime.now();
        a.reviewedAt = LocalDateTime.now();
        a.needsReview = false;
        a.reviewReason = null;
        if (a.id == null) {
            em.persist(a);
        }
        replaceAccess(a, visibility == Visibility.CONFIDENTIAL ? f.access() : List.of());
        indexer.indexArticle(a, true);
        return a;
    }

    public List<ArticleAccess> access(KnowledgeArticle a) {
        if (a.id == null) {
            return List.of();
        }
        return em.createQuery("select x from ArticleAccess x where x.article.id = :a", ArticleAccess.class)
                .setParameter("a", a.id).getResultList();
    }

    private void replaceAccess(KnowledgeArticle a, List<String> principals) {
        em.createQuery("delete from ArticleAccess x where x.article.id = :a").setParameter("a", a.id).executeUpdate();
        Set<String> seen = new HashSet<>();
        for (String p : principals == null ? List.<String>of() : principals) {
            if (p == null || !seen.add(p)) {
                continue;
            }
            ArticleAccess x = new ArticleAccess();
            x.article = a;
            if (p.startsWith("u:")) {
                try {
                    x.user = em.find(AppUser.class, Long.parseLong(p.substring(2)));
                } catch (NumberFormatException ignored) {
                    // skipped below
                }
            } else if (p.startsWith("g:")) {
                x.group = em.find(EntraGroup.class, p.substring(2));
            }
            if (x.user != null || x.group != null) {
                em.persist(x);
            }
        }
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (DateTimeParseException e) {
            throw new WorkflowException(I18n.t("error.kb.dateInvalid"));
        }
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
