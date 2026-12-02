package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.i18n.I18n;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.persistence.EntityManager;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;

import java.util.*;

/**
 * The current person's {@link Viewer}, built once per request from
 * <ul>
 *   <li>roles given to the person directly ({@code space_role.user_id}),</li>
 *   <li>roles given to Entra groups the person is in ({@code app_user_group}, filled at login),</li>
 *   <li>the implicit rule: IT agents own the space "IT" and administer the platform.</li>
 * </ul>
 * Accessible in templates via {@code {inject:access...}}.
 */
@Named("access")
@RequestScoped
public class SpaceAccess {

    @Inject
    CurrentUser currentUser;

    @Inject
    EntityManager em;

    private Viewer viewer;
    private VisibilityFilter filter;

    public Viewer viewer() {
        if (viewer == null) {
            viewer = load(currentUser.get());
        }
        return viewer;
    }

    public VisibilityFilter filter() {
        if (filter == null) {
            filter = new VisibilityFilter(viewer());
        }
        return filter;
    }

    /** Builds the viewer for any user (also used by tests and background checks). */
    public Viewer load(AppUser u) {
        Set<String> groups = new HashSet<>(em.createNativeQuery(
                        "select group_id from app_user_group where user_id = :u", String.class)
                .setParameter("u", u.id).getResultList());
        Map<Long, Set<SpaceRole>> roles = new HashMap<>();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                        select r.space_id, r.role from space_role r
                        where r.user_id = :u
                           or r.group_id in (select g.group_id from app_user_group g where g.user_id = :u)
                        """)
                .setParameter("u", u.id).getResultList();
        for (Object[] r : rows) {
            SpaceRole role = SpaceRole.parse((String) r[1]);
            if (role != null) {
                roles.computeIfAbsent(((Number) r[0]).longValue(), k -> EnumSet.noneOf(SpaceRole.class)).add(role);
            }
        }
        boolean it = u.role == Role.IT_AGENT;
        if (it) {
            em.createQuery("select s.id from KnowledgeSpace s where s.slug = :slug", Long.class)
                    .setParameter("slug", KnowledgeSpace.IT).getResultStream().findFirst()
                    .ifPresent(id -> roles.computeIfAbsent(id, k -> EnumSet.noneOf(SpaceRole.class))
                            .addAll(EnumSet.of(SpaceRole.OWNER, SpaceRole.HANDLER)));
        }
        return new Viewer(u.id, u.location, groups, it, roles);
    }

    // ------------------------------------------------------------------ articles

    public boolean canRead(KnowledgeArticle a) {
        return viewer().canRead(ref(a));
    }

    /** 404 rather than 403: a restricted article's existence is not revealed. */
    public void requireRead(KnowledgeArticle a) {
        if (!canRead(a)) {
            throw new NotFoundException(I18n.t("error.article.notFound"));
        }
    }

    public boolean canEdit(KnowledgeArticle a) {
        return viewer().canEdit(a.space.id);
    }

    public void requireEdit(KnowledgeSpace s) {
        if (s == null || !viewer().canEdit(s.id)) {
            throw new ForbiddenException(I18n.t("error.space.noEdit"));
        }
    }

    public Viewer.ArticleRef ref(KnowledgeArticle a) {
        List<Long> users = List.of();
        List<String> groups = List.of();
        if (a.visibility == Visibility.CONFIDENTIAL && a.id != null) {
            List<ArticleAccess> acl = em.createQuery("select x from ArticleAccess x where x.article.id = :a",
                    ArticleAccess.class).setParameter("a", a.id).getResultList();
            users = acl.stream().filter(x -> x.user != null).map(x -> x.user.id).toList();
            groups = acl.stream().filter(x -> x.group != null).map(x -> x.group.groupId).toList();
        }
        return new Viewer.ArticleRef(a.space.id, a.visibility, a.getLocations(), users, groups);
    }

    // ------------------------------------------------------------------ spaces

    public boolean canManage(KnowledgeSpace s) {
        return s != null && viewer().canManage(s.id);
    }

    public void requireManage(KnowledgeSpace s) {
        if (!canManage(s)) {
            throw new ForbiddenException(I18n.t("error.space.noManage"));
        }
    }

    public void requireAdmin() {
        if (!viewer().platformAdmin()) {
            throw new ForbiddenException(I18n.t("error.admin.only"));
        }
    }

    /** Spaces the person may write in (editor pickers). */
    public List<KnowledgeSpace> editableSpaces() {
        Set<Long> ids = viewer().spacesWith(SpaceRole.EDITOR);
        if (ids.isEmpty()) {
            return List.of();
        }
        return em.createQuery("select s from KnowledgeSpace s where s.id in :ids order by s.sortOrder, s.nameDe",
                KnowledgeSpace.class).setParameter("ids", ids).getResultList();
    }

    // ------------------------------------------------------------------ for templates

    public boolean isAdmin() {
        return viewer().platformAdmin();
    }

    /** Shows the "Wissenspflege" navigation entry. */
    public boolean isEditor() {
        return viewer().isEditorAnywhere();
    }

    /** Shows the "Verwaltung" entry: platform admins and owners of any space. */
    public boolean isManager() {
        return viewer().platformAdmin() || !viewer().spacesWith(SpaceRole.OWNER).isEmpty();
    }

    public boolean editorOf(KnowledgeSpace s) {
        return s != null && viewer().canEdit(s.id);
    }

    public boolean managerOf(KnowledgeSpace s) {
        return canManage(s);
    }

    public boolean editorOfArticle(KnowledgeArticle a) {
        return a != null && canEdit(a);
    }
}
