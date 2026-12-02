package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.knowledge.SpaceService;
import com.elsta.braindesk.knowledge.SpaceService.Names;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.security.SpaceAccess;
import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.net.URI;
import java.util.List;

/**
 * Administration of knowledge spaces.
 * <ul>
 *   <li>Platform admins (IT): create spaces, register Entra groups, manage every space.</li>
 *   <li>Space owners: their space's texts, roles and categories.</li>
 * </ul>
 */
@Path("/admin")
@Produces(MediaType.TEXT_HTML)
public class AdminResource {

    @Inject
    SpaceAccess access;

    @Inject
    SpaceService spaces;

    @Inject
    CurrentUser currentUser;

    @Inject
    AppUserRepository users;

    @GET
    public TemplateInstance index() {
        return overview(null);
    }

    // ------------------------------------------------------------------ spaces

    @GET
    @Path("spaces/new")
    public TemplateInstance newSpace() {
        access.requireAdmin();
        KnowledgeSpace s = new KnowledgeSpace();
        s.slug = "";
        s.nameDe = "";
        return spaceView(s, true, null, null);
    }

    @GET
    @Path("spaces/{slug}")
    public TemplateInstance space(@RestPath String slug, @RestQuery Long category) {
        KnowledgeSpace s = spaces.requireSlug(slug);
        access.requireManage(s);
        return spaceView(s, false, null, category);
    }

    @POST
    @Path("spaces")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object saveSpace(@RestForm Long id, @RestForm String slug,
                            @RestForm String nameDe, @RestForm String nameEn, @RestForm String nameSl, @RestForm String nameBs,
                            @RestForm String descDe, @RestForm String descEn, @RestForm String descSl, @RestForm String descBs,
                            @RestForm String icon, @RestForm String defaultVisibility, @RestForm Integer sortOrder,
                            @RestForm String active) {
        KnowledgeSpace existing = id == null ? null : spaces.listAll().stream().filter(x -> x.id.equals(id))
                .findFirst().orElseThrow(NotFoundException::new);
        if (existing == null) {
            access.requireAdmin();
        } else {
            access.requireManage(existing);
        }
        boolean admin = access.isAdmin();
        // owners may change texts, icon and default visibility; order and active flag stay with the admins
        int order = admin && sortOrder != null ? sortOrder : existing == null ? 100 : existing.sortOrder;
        boolean isActive = admin ? active != null : existing == null || existing.active;
        try {
            KnowledgeSpace s = spaces.saveSpace(id, slug, new Names(nameDe, nameEn, nameSl, nameBs),
                    new Names(descDe, descEn, descSl, descBs), icon, Visibility.parse(defaultVisibility), order, isActive);
            return Response.seeOther(URI.create("/admin/spaces/" + s.slug)).build();
        } catch (WorkflowException e) {
            KnowledgeSpace draft = existing != null ? existing : new KnowledgeSpace();
            if (existing == null) {
                draft.slug = slug == null ? "" : slug;
            }
            draft.nameDe = nameDe == null ? "" : nameDe;
            draft.nameEn = nameEn;
            draft.nameSl = nameSl;
            draft.nameBs = nameBs;
            draft.descriptionDe = descDe;
            draft.descriptionEn = descEn;
            draft.descriptionSl = descSl;
            draft.descriptionBs = descBs;
            draft.icon = icon == null || icon.isBlank() ? draft.icon : icon;
            return spaceView(draft, existing == null, e.getMessage(), null);
        }
    }

    // ------------------------------------------------------------------ roles

    @POST
    @Path("spaces/{slug}/roles")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object addRole(@RestPath String slug, @RestForm String role, @RestForm String principal) {
        KnowledgeSpace s = spaces.requireSlug(slug);
        access.requireManage(s);
        try {
            spaces.addRole(s, SpaceRole.parse(role), principal, currentUser.get());
            return Response.seeOther(URI.create("/admin/spaces/" + slug + "#roles")).build();
        } catch (WorkflowException e) {
            return spaceView(s, false, e.getMessage(), null);
        }
    }

    @POST
    @Path("spaces/{slug}/roles/{roleId}/delete")
    public Response removeRole(@RestPath String slug, @RestPath Long roleId) {
        KnowledgeSpace s = spaces.requireSlug(slug);
        access.requireManage(s);
        spaces.removeRole(s, roleId, currentUser.get());
        return Response.seeOther(URI.create("/admin/spaces/" + slug + "#roles")).build();
    }

    // ------------------------------------------------------------------ categories

    @POST
    @Path("spaces/{slug}/categories")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object saveCategory(@RestPath String slug, @RestForm Long id, @RestForm Long parent,
                               @RestForm String nameDe, @RestForm String nameEn, @RestForm String nameSl,
                               @RestForm String nameBs, @RestForm String icon, @RestForm Integer sortOrder,
                               @RestForm String active) {
        KnowledgeSpace s = spaces.requireSlug(slug);
        access.requireManage(s);
        try {
            spaces.saveCategory(s, id, parent, new Names(nameDe, nameEn, nameSl, nameBs), icon,
                    sortOrder == null ? 100 : sortOrder, id == null || active != null);
            return Response.seeOther(URI.create("/admin/spaces/" + slug + "#categories")).build();
        } catch (WorkflowException e) {
            return spaceView(s, false, e.getMessage(), id);
        }
    }

    // ------------------------------------------------------------------ Entra groups

    @POST
    @Path("groups")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object saveGroup(@RestForm String groupId, @RestForm String displayName) {
        access.requireAdmin();
        try {
            spaces.saveGroup(groupId, displayName);
            return Response.seeOther(URI.create("/admin#groups")).build();
        } catch (WorkflowException e) {
            return overview(e.getMessage());
        }
    }

    @POST
    @Path("groups/{groupId}/delete")
    public Response deleteGroup(@RestPath String groupId) {
        access.requireAdmin();
        spaces.deleteGroup(groupId);
        return Response.seeOther(URI.create("/admin#groups")).build();
    }

    // ------------------------------------------------------------------ helpers

    private TemplateInstance overview(String error) {
        if (!access.isManager()) {
            throw new ForbiddenException();
        }
        boolean admin = access.isAdmin();
        List<KnowledgeSpace> list = spaces.listAll().stream().filter(access::canManage).toList();
        return Templates.admin(new Views.AdminView(list, admin ? spaces.groups() : List.of(), admin, error));
    }

    private TemplateInstance spaceView(KnowledgeSpace s, boolean isNew, String error, Long editCategory) {
        return Templates.adminSpace(new Views.AdminSpaceView(s, isNew,
                isNew ? List.of() : spaces.roles(s.id),
                isNew ? List.of() : spaces.categories(s.id, false),
                users.listActiveByName(), spaces.groups(), SpaceRole.values(), Visibility.values(),
                access.isAdmin(), error, editCategory));
    }
}
