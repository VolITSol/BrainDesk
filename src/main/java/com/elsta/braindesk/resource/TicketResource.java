package com.elsta.braindesk.resource;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.ai.AiSettings;
import com.elsta.braindesk.ai.ChangeRequestAiService;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.AttachmentInfo;
import com.elsta.braindesk.repository.TicketAttachmentRepository;
import com.elsta.braindesk.repository.TicketCommentRepository;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.TicketApprovalRepository;
import com.elsta.braindesk.repository.TicketWatcherRepository;
import com.elsta.braindesk.request.RequestCategory;
import com.elsta.braindesk.request.RequestFormService;
import com.elsta.braindesk.security.AccessPolicy;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.*;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestHeader;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.util.*;

@Path("/tickets")
@Produces(MediaType.TEXT_HTML)
public class TicketResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketService ticketService;

    @Inject
    TicketRepository tickets;

    @Inject
    TicketCommentRepository comments;

    @Inject
    TicketAttachmentRepository attachments;

    @Inject
    TicketWorkflow workflow;

    @Inject
    AccessPolicy policy;

    @Inject
    KnowledgeService knowledge;

    @Inject
    com.elsta.braindesk.security.SpaceAccess spaceAccess;

    @Inject
    MarkdownRenderer markdown;

    @Inject
    ChangeRequestAiService aiService;

    @Inject
    AiSettings aiSettings;

    @Inject
    RequestFormService requestForms;

    @Inject
    TicketApprovalRepository approvals;

    @Inject
    TicketWatcherRepository watchers;

    @Inject
    AppUserRepository users;

    // ------------------------------------------------------------------ list

    @GET
    public TemplateInstance list(@RestQuery String status, @RestQuery String type, @RestQuery String location,
                                 @RestQuery String q, @RestQuery String scope) {
        Views.TicketListView view = buildList(status, type, location, q, scope);
        return Templates.ticketList(view);
    }

    /** HTMX: filtered rows only. */
    @GET
    @Path("rows")
    public TemplateInstance rows(@RestQuery String status, @RestQuery String type, @RestQuery String location,
                                 @RestQuery String q, @RestQuery String scope) {
        Views.TicketListView view = buildList(status, type, location, q, scope);
        return Templates.ticketRows(view.tickets(), view.itMode());
    }

    private Views.TicketListView buildList(String status, String type, String location, String q, String scope) {
        AppUser me = currentUser.get();
        boolean it = me.role == Role.IT_AGENT;
        boolean mine = !it || "mine".equals(scope);
        Collection<TicketStatus> statuses;
        if (status == null || status.isBlank()) {
            statuses = it && !mine ? List.of(TicketStatus.OPEN, TicketStatus.APPROVED, TicketStatus.IN_PROGRESS) : null;
        } else if ("all".equals(status)) {
            statuses = null;
        } else {
            statuses = List.of(parse(TicketStatus.class, status));
        }
        var filter = new TicketRepository.TicketFilter(mine ? me : null, statuses,
                parse(TicketType.class, type), parse(Location.class, location), null, q);
        String heading = mine ? I18n.t("tickets.heading.mine") : I18n.t("tickets.heading.queue");
        return new Views.TicketListView(heading, it && !mine, tickets.search(filter),
                status == null ? "" : status, type == null ? "" : type, location == null ? "" : location,
                q == null ? "" : q, mine);
    }

    // ------------------------------------------------------------------ create

    @GET
    @Path("new")
    public TemplateInstance newTicket(@RestQuery String type, @RestQuery String category) {
        TicketType t = "SERVICE_REQUEST".equals(type) ? TicketType.SERVICE_REQUEST : TicketType.INCIDENT;
        return Templates.ticketNew(t, null, "", "", "", RequestCategory.values(),
                RequestCategory.parse(category), "", List.of());
    }

    /** HTMX: smart deflection – matching knowledge base articles while the user is typing. */
    @GET
    @Path("deflect")
    public TemplateInstance deflect(@RestQuery String title, @RestQuery String description) {
        return Templates.deflection(knowledge.suggest(title, description, spaceAccess.filter()));
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Object create(@RestForm String type, @RestForm String title, @RestForm String description,
                         @RestForm String businessJustification, @RestForm String priority,
                         @RestForm String requestCategory, @RestForm String requestData,
                         @RestForm("files") List<FileUpload> files,
                         @RestForm("watcherIds") List<Long> watcherIds) {
        TicketType t = "SERVICE_REQUEST".equals(type) ? TicketType.SERVICE_REQUEST : TicketType.INCIDENT;
        RequestCategory category = RequestCategory.parse(requestCategory);
        try {
            Ticket ticket = ticketService.create(new TicketService.NewTicket(t, title, description, businessJustification,
                    "HIGH".equals(priority) ? Priority.HIGH : Priority.NORMAL, category, requestData,
                    watcherIds), currentUser.get(), files);
            return Response.seeOther(java.net.URI.create("/tickets/" + ticket.id + "?created=1")).build();
        } catch (WorkflowException e) {
            return Templates.ticketNew(t, e.getMessage(), nz(title), nz(description), nz(businessJustification),
                    RequestCategory.values(), category, nz(requestData),
                    watcherIds == null ? List.of() : watcherIds);
        }
    }

    // ------------------------------------------------------------------ detail

    @GET
    @Path("{id}")
    public TemplateInstance detail(@RestPath Long id) {
        AppUser me = currentUser.get();
        Ticket t = ticketService.get(id);
        policy.requireView(t, me);

        boolean internal = policy.canSeeInternalNotes(me);
        List<AttachmentInfo> allAttachments = attachments.infos(id);
        Map<Long, List<AttachmentInfo>> byComment = new HashMap<>();
        List<AttachmentInfo> original = new ArrayList<>();
        for (AttachmentInfo a : allAttachments) {
            if (a.commentId() == null) {
                original.add(a);
            } else {
                byComment.computeIfAbsent(a.commentId(), k -> new ArrayList<>()).add(a);
            }
        }
        List<Views.TimelineEntry> timeline = comments.timeline(id, internal).stream()
                .map(c -> new Views.TimelineEntry(c, byComment.getOrDefault(c.id, List.of())))
                .toList();

        List<TicketApproval> approvalChain = approvals.listFor(id);
        List<AppUser> watcherUsers = watchers.listFor(id).stream().map(w -> w.user).toList();
        Set<Long> excluded = new HashSet<>();
        watcherUsers.forEach(u -> excluded.add(u.id));
        excluded.add(t.creator.id);
        List<AppUser> candidates = users.listActiveByName().stream().filter(u -> !excluded.contains(u.id)).toList();

        boolean isCreator = policy.isCreator(t, me);
        boolean awaitingRequester = t.type == TicketType.CHANGE_REQUEST && t.status == TicketStatus.DRAFT_AI_REVIEW;
        return Templates.ticketDetail(new Views.TicketDetailView(t, timeline, original, Views.steps(t),
                workflow.availableActions(t, me).stream()
                        .filter(a -> a != WorkflowAction.APPROVE && a != WorkflowAction.REJECT).toList(),
                markdown.render(t.aiStructuredSpec),
                policy.canDecideApproval(t, me) && t.status == TicketStatus.PENDING_APPROVAL,
                policy.canComment(t, me), internal, isCreator, me.role == Role.IT_AGENT, awaitingRequester,
                aiSettings.getProviderLabel(),
                t.isHasRequestForm() ? requestForms.render(t.requestCategory, t.requestData) : List.of(),
                approvalChain, watcherUsers, candidates, policy.canManageWatchers(t, me),
                watcherUsers.stream().anyMatch(u -> u.id.equals(me.id))));
    }

    // ------------------------------------------------------------------ watchers

    @POST
    @Path("{id}/watchers")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response addWatchers(@RestPath Long id, @RestForm("watcherIds") List<Long> watcherIds,
                                @RestHeader("HX-Request") String hxRequest) {
        ticketService.addWatchers(id, currentUser.get(), watcherIds);
        return redirect(hxRequest, "/tickets/" + id);
    }

    @POST
    @Path("{id}/watchers/{userId}/remove")
    public Response removeWatcher(@RestPath Long id, @RestPath Long userId, @RestHeader("HX-Request") String hxRequest) {
        AppUser me = currentUser.get();
        ticketService.removeWatcher(id, me, userId);
        // a watcher who removed themselves may no longer see the ticket
        boolean stillVisible = policy.canView(ticketService.get(id), me);
        return redirect(hxRequest, stillVisible ? "/tickets/" + id : "/tickets");
    }

    @POST
    @Path("{id}/comments")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Response comment(@RestPath Long id, @RestForm String body, @RestForm String internal,
                            @RestForm("files") List<FileUpload> files,
                            @RestHeader("HX-Request") String hxRequest) {
        boolean reevaluate = ticketService.addComment(id, currentUser.get(), body, "on".equals(internal), files);
        if (reevaluate) {
            aiService.evaluate(id);
        }
        return redirect(hxRequest, "/tickets/" + id + "#latest");
    }

    @POST
    @Path("{id}/actions/{action}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response action(@RestPath Long id, @RestPath String action, @RestForm String note,
                           @RestHeader("HX-Request") String hxRequest) {
        WorkflowAction a = parse(WorkflowAction.class, action);
        if (a == null) {
            throw new BadRequestException(I18n.t("error.action.unknown"));
        }
        ticketService.perform(id, a, currentUser.get(), note);
        return redirect(hxRequest, "/tickets/" + id);
    }

    @POST
    @Path("{id}/priority")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response priority(@RestPath Long id, @RestForm String priority, @RestHeader("HX-Request") String hxRequest) {
        ticketService.setPriority(id, "HIGH".equals(priority) ? Priority.HIGH : Priority.NORMAL, currentUser.get());
        return redirect(hxRequest, "/tickets/" + id);
    }

    // ------------------------------------------------------------------ helpers

    static Response redirect(String hxRequest, String location) {
        if ("true".equals(hxRequest)) {
            return Response.noContent().header("HX-Redirect", location).build();
        }
        return Response.seeOther(java.net.URI.create(location)).build();
    }

    static <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
