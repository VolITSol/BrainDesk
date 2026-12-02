package com.elsta.braindesk.resource;

import com.elsta.braindesk.i18n.LocaleContext;
import com.elsta.braindesk.i18n.Lang;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.security.AuthSettings;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.security.MockUserResolver;
import com.elsta.braindesk.service.KnowledgeService;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** Portal hub (start page) and the demo user switcher. */
@Path("/")
public class PortalResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketRepository tickets;

    @Inject
    AppUserRepository users;

    @Inject
    KnowledgeService knowledge;

    @Inject
    AuthSettings auth;

    @Inject
    com.elsta.braindesk.security.SpaceAccess spaceAccess;

    @Inject
    com.elsta.braindesk.knowledge.SpaceService spaces;

    @GET
    @Produces(MediaType.TEXT_HTML)
    public TemplateInstance home() {
        AppUser me = currentUser.get();
        Map<Long, Long> counts = knowledge.spaceCounts(spaceAccess.filter());
        List<Views.SpaceCount> spaceList = spaces.listActive().stream()
                .filter(s -> counts.getOrDefault(s.id, 0L) > 0)
                .map(s -> new Views.SpaceCount(s, counts.get(s.id))).toList();

        List<Ticket> pending = me.role == Role.APPROVER ? tickets.pendingApprovalsFor(me) : List.of();
        Views.ItStats stats = null;
        List<Ticket> queue = List.of();
        if (me.role == Role.IT_AGENT) {
            Map<TicketStatus, Long> c = tickets.countByStatus();
            stats = new Views.ItStats(c.get(TicketStatus.OPEN), c.get(TicketStatus.APPROVED),
                    c.get(TicketStatus.IN_PROGRESS), c.get(TicketStatus.PENDING_APPROVAL),
                    c.get(TicketStatus.DRAFT_AI_REVIEW));
            queue = tickets.search(new TicketRepository.TicketFilter(null,
                    List.of(TicketStatus.OPEN, TicketStatus.APPROVED, TicketStatus.IN_PROGRESS),
                    null, null, null, null)).stream().limit(6).toList();
        }
        return Templates.home(new Views.HomeView(me, tickets.listByCreator(me, true, 6), knowledge.popular(spaceAccess.filter(), 5),
                spaceList, pending, stats, queue));
    }

    /** Language switcher: remembers the choice in a cookie for one year. */
    @POST
    @Path("lang")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response switchLanguage(@RestForm String lang, @RestForm String returnTo) {
        Lang l = Lang.parse(lang);
        if (l == null) {
            throw new BadRequestException(I18n.t("error.lang.unknown"));
        }
        String target = returnTo != null && returnTo.startsWith("/") && !returnTo.startsWith("//") ? returnTo : "/";
        NewCookie cookie = new NewCookie.Builder(LocaleContext.COOKIE)
                .value(l.code)
                .path("/")
                .sameSite(NewCookie.SameSite.LAX)
                .maxAge(60 * 60 * 24 * 365)
                .build();
        return Response.seeOther(URI.create(target)).cookie(cookie).build();
    }

    /** Demo user switcher (mock authentication). */
    @POST
    @Path("switch-user")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response switchUser(@RestForm Long userId, @RestForm String returnTo) {
        if (!auth.isMock()) {
            // With Entra ID nobody may impersonate another user
            throw new ForbiddenException(I18n.t("error.user.switchDisabled"));
        }
        AppUser user = userId == null ? null : users.findById(userId);
        if (user == null) {
            throw new BadRequestException(I18n.t("error.user.unknown"));
        }
        String target = returnTo != null && returnTo.startsWith("/") && !returnTo.startsWith("//") ? returnTo : "/";
        // Ticket pages may not be visible for the new user -> go to start page in that case
        if (target.startsWith("/tickets/") || target.startsWith("/approvals")) {
            target = "/";
        }
        NewCookie cookie = new NewCookie.Builder(MockUserResolver.COOKIE)
                .value(String.valueOf(user.id))
                .path("/")
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.LAX)
                .maxAge(60 * 60 * 24 * 30)
                .build();
        return Response.seeOther(URI.create(target)).cookie(cookie).build();
    }

    /**
     * Entra ID redirect URI. Quarkus OIDC handles the code exchange and normally redirects to the originally
     * requested page before this method runs; it is only a fallback.
     */
    @GET
    @Path("auth/callback")
    public Response authCallback() {
        return Response.seeOther(URI.create("/")).build();
    }

    /** Landing page after signing out (public, otherwise Entra would sign the user in again right away). */
    @GET
    @Path("logged-out")
    @Produces(MediaType.TEXT_HTML)
    public TemplateInstance loggedOut() {
        return Templates.loggedOut(null);
    }
}
