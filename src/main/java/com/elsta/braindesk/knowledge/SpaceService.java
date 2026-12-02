package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.service.WorkflowException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import org.jboss.logging.Logger;

import java.util.*;
import java.util.regex.Pattern;

/** Knowledge spaces, their categories and roles, and the registered Entra groups. */
@ApplicationScoped
public class SpaceService {

    private static final Logger LOG = Logger.getLogger(SpaceService.class);
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9][a-z0-9-]{0,39}$");
    private static final Pattern ICON = Pattern.compile("^[a-z0-9-]{1,40}$");
    /** Entra object ids are GUIDs. */
    private static final Pattern GUID = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @Inject
    EntityManager em;

    /** Localized texts of a space or category form. */
    public record Names(String de, String en, String sl, String bs) {
        String req() {
            if (de == null || de.isBlank()) {
                throw new WorkflowException(I18n.t("error.space.nameMissing"));
            }
            return cut(de, 120);
        }
    }

    // ------------------------------------------------------------------ reading

    public KnowledgeSpace bySlug(String slug) {
        if (slug == null) {
            return null;
        }
        return em.createQuery("select s from KnowledgeSpace s where s.slug = :s", KnowledgeSpace.class)
                .setParameter("s", slug).getResultStream().findFirst().orElse(null);
    }

    public KnowledgeSpace requireSlug(String slug) {
        KnowledgeSpace s = bySlug(slug);
        if (s == null) {
            throw new NotFoundException(I18n.t("error.space.notFound"));
        }
        return s;
    }

    public KnowledgeSpace itSpace() {
        return bySlug(KnowledgeSpace.IT);
    }

    public List<KnowledgeSpace> listAll() {
        return em.createQuery("select s from KnowledgeSpace s order by s.active desc, s.sortOrder, s.nameDe",
                KnowledgeSpace.class).getResultList();
    }

    public List<KnowledgeSpace> listActive() {
        return em.createQuery("select s from KnowledgeSpace s where s.active = true order by s.sortOrder, s.nameDe",
                KnowledgeSpace.class).getResultList();
    }

    /** All categories of a space in tree order (parents directly followed by their children). */
    public List<KbCategory> categories(long spaceId, boolean activeOnly) {
        List<KbCategory> all = em.createQuery("select c from KbCategory c where c.space.id = :s"
                        + (activeOnly ? " and c.active = true" : "") + " order by c.sortOrder, c.nameDe", KbCategory.class)
                .setParameter("s", spaceId).getResultList();
        List<KbCategory> out = new ArrayList<>();
        addChildren(all, null, out);
        // orphans (parent inactive while child active) at the end
        all.stream().filter(c -> !out.contains(c)).forEach(out::add);
        return out;
    }

    private static void addChildren(List<KbCategory> all, KbCategory parent, List<KbCategory> out) {
        for (KbCategory c : all) {
            if (Objects.equals(c.parent == null ? null : c.parent.id, parent == null ? null : parent.id)) {
                out.add(c);
                addChildren(all, c, out);
            }
        }
    }

    public KbCategory category(Long id) {
        return id == null ? null : em.find(KbCategory.class, id);
    }

    /** A category and all its subcategories (filter "category incl. children"). */
    public Set<Long> withDescendants(KbCategory c) {
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(c.id);
        List<KbCategory> all = categories(c.space.id, false);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (KbCategory x : all) {
                if (x.parent != null && ids.contains(x.parent.id) && ids.add(x.id)) {
                    grew = true;
                }
            }
        }
        return ids;
    }

    public List<SpaceRoleAssignment> roles(long spaceId) {
        return em.createQuery("select r from SpaceRoleAssignment r where r.space.id = :s order by r.role, r.id",
                SpaceRoleAssignment.class).setParameter("s", spaceId).getResultList();
    }

    public List<EntraGroup> groups() {
        return em.createQuery("select g from EntraGroup g order by g.displayName", EntraGroup.class).getResultList();
    }

    public EntraGroup group(String id) {
        return id == null || id.isBlank() ? null : em.find(EntraGroup.class, id.trim().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ spaces (platform admin)

    @Transactional
    public KnowledgeSpace saveSpace(Long id, String slug, Names names, Names descriptions, String icon,
                                    Visibility defaultVisibility, int sortOrder, boolean active) {
        KnowledgeSpace s = id == null ? new KnowledgeSpace() : em.find(KnowledgeSpace.class, id);
        if (s == null) {
            throw new NotFoundException(I18n.t("error.space.notFound"));
        }
        if (id == null) {
            String sl = slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
            if (!SLUG.matcher(sl).matches()) {
                throw new WorkflowException(I18n.t("error.space.slugInvalid"));
            }
            if (bySlug(sl) != null) {
                throw new WorkflowException(I18n.t("error.space.slugTaken", sl));
            }
            s.slug = sl;
        }
        if (s.isIt() && !active) {
            throw new WorkflowException(I18n.t("error.space.itRequired"));
        }
        s.nameDe = names.req();
        s.nameEn = opt(names.en(), 120);
        s.nameSl = opt(names.sl(), 120);
        s.nameBs = opt(names.bs(), 120);
        s.descriptionDe = opt(descriptions.de(), 400);
        s.descriptionEn = opt(descriptions.en(), 400);
        s.descriptionSl = opt(descriptions.sl(), 400);
        s.descriptionBs = opt(descriptions.bs(), 400);
        s.icon = icon(icon, "book-open");
        s.defaultVisibility = defaultVisibility == null ? Visibility.INTERNAL : defaultVisibility;
        s.sortOrder = sortOrder;
        s.active = active;
        if (id == null) {
            em.persist(s);
            LOG.infof("Wissensbereich '%s' angelegt", s.slug);
        }
        return s;
    }

    // ------------------------------------------------------------------ categories (space owners)

    @Transactional
    public KbCategory saveCategory(KnowledgeSpace space, Long id, Long parentId, Names names, String icon,
                                   int sortOrder, boolean active) {
        KbCategory c = id == null ? new KbCategory() : em.find(KbCategory.class, id);
        if (c == null || (id != null && !c.space.id.equals(space.id))) {
            throw new NotFoundException(I18n.t("error.category.notFound"));
        }
        KbCategory parent = parentId == null ? null : em.find(KbCategory.class, parentId);
        if (parent != null) {
            if (!parent.space.id.equals(space.id)) {
                throw new WorkflowException(I18n.t("error.category.parentInvalid"));
            }
            for (KbCategory p = parent; p != null; p = p.parent) {
                if (id != null && p.id.equals(id)) {
                    throw new WorkflowException(I18n.t("error.category.parentInvalid"));
                }
            }
        }
        c.space = space;
        c.parent = parent;
        c.nameDe = names.req();
        c.nameEn = opt(names.en(), 120);
        c.nameSl = opt(names.sl(), 120);
        c.nameBs = opt(names.bs(), 120);
        c.icon = icon(icon, "folder");
        c.sortOrder = sortOrder;
        c.active = active;
        if (id == null) {
            em.persist(c);
        }
        return c;
    }

    // ------------------------------------------------------------------ roles (space owners)

    /**
     * @param principal "u:&lt;user id&gt;" or "g:&lt;group id&gt;"
     */
    @Transactional
    public void addRole(KnowledgeSpace space, SpaceRole role, String principal, AppUser by) {
        if (role == null || principal == null) {
            throw new WorkflowException(I18n.t("error.role.incomplete"));
        }
        SpaceRoleAssignment r = new SpaceRoleAssignment();
        r.space = em.find(KnowledgeSpace.class, space.id);
        r.role = role;
        r.createdBy = by;
        if (principal.startsWith("u:")) {
            r.user = em.find(AppUser.class, parseLong(principal.substring(2)));
        } else if (principal.startsWith("g:")) {
            r.group = group(principal.substring(2));
        }
        if (r.user == null && r.group == null) {
            throw new WorkflowException(I18n.t("error.role.incomplete"));
        }
        boolean exists = roles(space.id).stream().anyMatch(x -> x.role == role
                && (r.user != null ? x.user != null && x.user.id.equals(r.user.id)
                : x.group != null && x.group.groupId.equals(r.group.groupId)));
        if (exists) {
            return;
        }
        em.persist(r);
        LOG.infof("Rolle %s im Bereich '%s' an %s vergeben (durch #%d)", role, space.slug, r.getPrincipalName(), by.id);
    }

    @Transactional
    public void removeRole(KnowledgeSpace space, long roleId, AppUser by) {
        SpaceRoleAssignment r = em.find(SpaceRoleAssignment.class, roleId);
        if (r == null || !r.space.id.equals(space.id)) {
            throw new NotFoundException();
        }
        LOG.infof("Rolle %s im Bereich '%s' von %s entfernt (durch #%d)", r.role, space.slug, r.getPrincipalName(), by.id);
        em.remove(r);
    }

    // ------------------------------------------------------------------ Entra groups (platform admin)

    @Transactional
    public void saveGroup(String groupId, String displayName) {
        String id = groupId == null ? "" : groupId.trim().toLowerCase(Locale.ROOT);
        if (!GUID.matcher(id).matches()) {
            throw new WorkflowException(I18n.t("error.group.idInvalid"));
        }
        if (displayName == null || displayName.isBlank()) {
            throw new WorkflowException(I18n.t("error.group.nameMissing"));
        }
        EntraGroup g = em.find(EntraGroup.class, id);
        if (g == null) {
            g = new EntraGroup();
            g.groupId = id;
            g.displayName = cut(displayName, 200);
            em.persist(g);
        } else {
            g.displayName = cut(displayName, 200);
        }
    }

    @Transactional
    public void deleteGroup(String groupId) {
        EntraGroup g = group(groupId);
        if (g != null) {
            em.remove(g); // role assignments and article access entries cascade in the database
            em.flush();
            em.clear();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String icon(String icon, String fallback) {
        String i = icon == null ? "" : icon.trim().toLowerCase(Locale.ROOT);
        return ICON.matcher(i).matches() ? i : fallback;
    }

    private static String opt(String s, int max) {
        return s == null || s.isBlank() ? null : cut(s, max);
    }

    private static String cut(String s, int max) {
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static Long parseLong(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
