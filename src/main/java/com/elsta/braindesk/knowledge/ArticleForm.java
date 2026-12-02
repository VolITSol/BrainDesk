package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.*;
import io.quarkus.qute.TemplateData;

import java.time.LocalDate;
import java.util.List;

/**
 * What the article editor submits (and shows again after a validation error).
 *
 * @param access     readers of a confidential article: "u:&lt;user id&gt;" or "g:&lt;Entra group id&gt;"
 * @param reviewDue  ISO date (yyyy-MM-dd) or blank
 */
@TemplateData
public record ArticleForm(Long id, String title, Long categoryId, String summary, String content, String tags,
                          Visibility visibility, List<String> locations, Long ownerId, String reviewDue,
                          List<String> access) {

    public static ArticleForm of(KnowledgeArticle a, List<ArticleAccess> acl) {
        return new ArticleForm(a.id, a.title, a.category == null ? null : a.category.id, nz(a.summary),
                a.contentMarkdown, nz(a.tags), a.visibility,
                a.getLocations().stream().map(Enum::name).toList(),
                a.owner == null ? null : a.owner.id,
                a.reviewDue == null ? "" : a.reviewDue.toString(),
                acl.stream().map(x -> x.user != null ? "u:" + x.user.id : "g:" + x.group.groupId).toList());
    }

    /** A new article: defaults from the space, the author as owner, review in 12 months. */
    public static ArticleForm blank(KnowledgeSpace space, AppUser author) {
        return new ArticleForm(null, "", null, "", "", "",
                space == null ? Visibility.INTERNAL : space.defaultVisibility, List.of(), author.id,
                LocalDate.now().plusMonths(12).toString(), List.of());
    }

    public boolean hasLocation(String code) {
        return locations != null && locations.contains(code);
    }

    public boolean hasUser(Long userId) {
        return access != null && access.contains("u:" + userId);
    }

    public boolean hasGroup(String groupId) {
        return access != null && access.contains("g:" + groupId);
    }

    public boolean isVisibility(String code) {
        return visibility != null && visibility.name().equals(code);
    }

    public ArticleForm withCategory(Long id) {
        return new ArticleForm(this.id, title, id, summary, content, tags, visibility, locations, ownerId, reviewDue, access);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
