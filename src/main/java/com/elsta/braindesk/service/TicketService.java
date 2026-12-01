package com.elsta.braindesk.service;

import com.elsta.braindesk.knowledge.KbSuggestionService;
import com.elsta.braindesk.knowledge.ArticleHealthService;
import com.elsta.braindesk.knowledge.KnowledgeIndexer;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.TicketApprovalRepository;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.repository.TicketWatcherRepository;
import com.elsta.braindesk.request.RequestCategory;
import com.elsta.braindesk.request.RequestFormService;
import com.elsta.braindesk.security.AccessPolicy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/** Business logic for tickets (creation, comments, approvals, IT processing). */
@ApplicationScoped
public class TicketService {

    @Inject
    TicketRepository tickets;

    @Inject
    TicketWorkflow workflow;

    @Inject
    TimelineService timeline;

    @Inject
    AttachmentService attachments;

    @Inject
    AccessPolicy policy;

    @Inject
    RequestFormService requestForms;

    @Inject
    AppUserRepository users;

    @Inject
    TicketApprovalRepository approvals;

    @Inject
    TicketWatcherRepository watchers;

    /**
     * @param category    kind of service request (null for incidents)
     * @param requestData JSON of the structured request form (ignored for "Sonstiges")
     */
    public record NewTicket(TicketType type, String title, String description, String businessJustification,
                            Priority priority, RequestCategory category, String requestData,
                            List<Long> watcherIds) {
    }

    @Inject
    KnowledgeIndexer indexer;

    @Inject
    ArticleHealthService health;

    @Inject
    KbSuggestionService kbSuggestions;

    public Ticket get(Long id) {
        Ticket t = tickets.findById(id);
        if (t == null) {
            throw new NotFoundException(I18n.t("error.ticket.notFound"));
        }
        return t;
    }

    /** Creates an incident or service request. */
    @Transactional
    public Ticket create(NewTicket input, AppUser creator, List<FileUpload> files) {
        if (input.type() == TicketType.CHANGE_REQUEST) {
            throw new IllegalArgumentException(I18n.t("error.ticket.crViaAi"));
        }
        boolean serviceRequest = input.type() == TicketType.SERVICE_REQUEST;
        RequestCategory category = serviceRequest
                ? (input.category() == null ? RequestCategory.OTHER : input.category()) : null;

        Ticket t = newTicket(input.type(), creator);
        t.requestCategory = category;
        AppUser departmentHead = null;
        if (category != null && !category.isFreeText()) {
            RequestFormService.Submission form = requestForms.validate(category, input.requestData());
            departmentHead = form.departmentHead();
            t.title = trim(form.title(), 200);
            t.description = form.description();
            t.businessJustification = blankToNull(form.justification());
            t.requestData = form.json();
        } else {
            require(input.title(), I18n.t("error.ticket.titleMissing"));
            require(input.description(), I18n.t("error.ticket.descriptionMissing"));
            if (serviceRequest) {
                require(input.businessJustification(), I18n.t("error.ticket.justificationMissing"));
            }
            t.title = trim(input.title(), 200);
            t.description = input.description().trim();
            t.businessJustification = blankToNull(input.businessJustification());
        }
        t.priority = input.priority() == null ? Priority.NORMAL : input.priority();
        tickets.persist(t);
        workflow.route(t, departmentHead);
        attachments.storeAll(t, null, creator, files, AttachmentSource.UPLOAD);
        indexer.indexTicket(t);
        health.onTicketCreated(t);
        List<Long> watcherIds = new ArrayList<>(input.watcherIds() == null ? List.of() : input.watcherIds());
        if (category != null && category.twoStageApproval) {
            // HR process: Personalabteilung follows on-/offboarding tickets automatically
            users.listHr().forEach(u -> watcherIds.add(u.id));
        }
        addWatchersInternal(t, creator, watcherIds);
        return t;
    }

    /** Creates a change request draft – the AI agent evaluates it afterwards. */
    @Transactional
    public Ticket createChangeRequest(String text, AppUser creator, List<FileUpload> files, FileUpload sketch,
                                      List<Long> watcherIds) {
        require(text, I18n.t("error.idea.textMissing"));
        Ticket t = newTicket(TicketType.CHANGE_REQUEST, creator);
        t.title = provisionalTitle(text);
        t.description = text.trim();
        tickets.persist(t);
        workflow.route(t);
        attachments.storeAll(t, null, creator, files, AttachmentSource.UPLOAD);
        indexer.indexTicket(t);
        if (sketch != null) {
            attachments.storeAll(t, null, creator, List.of(sketch), AttachmentSource.SKETCH);
        }
        addWatchersInternal(t, creator, watcherIds);
        return t;
    }

    /**
     * Adds a comment.
     *
     * @return true if the AI agent should re-evaluate the ticket (creator answered AI questions)
     */
    @Transactional
    public boolean addComment(Long ticketId, AppUser author, String body, boolean internal, List<FileUpload> files) {
        Ticket t = get(ticketId);
        if (!policy.canComment(t, author)) {
            throw new ForbiddenException(I18n.t("error.comment.forbidden"));
        }
        boolean hasFiles = files != null && files.stream().anyMatch(f -> f != null && f.size() > 0);
        if ((body == null || body.isBlank()) && !hasFiles) {
            throw new WorkflowException(I18n.t("error.comment.empty"));
        }
        boolean isInternal = internal && policy.canSeeInternalNotes(author);
        String text = body == null || body.isBlank() ? I18n.stored("tl.fileAttached") : body.trim();
        TicketComment c = timeline.comment(t, author, text, isInternal);
        attachments.storeAll(t, c.id, author, files, AttachmentSource.UPLOAD);
        t.updatedAt = java.time.LocalDateTime.now();
        return t.type == TicketType.CHANGE_REQUEST
                && t.status == TicketStatus.DRAFT_AI_REVIEW
                && policy.isCreator(t, author)
                && !isInternal;
    }

    /**
     * Approves the current stage. If another stage follows (e.g. Geschäftsführung after Abteilungsleitung),
     * the ticket stays in PENDING_APPROVAL and moves to the next approver; otherwise it goes to IT.
     */
    @Transactional
    public Ticket approve(Long ticketId, AppUser approver, String note) {
        Ticket t = get(ticketId);
        // validates status and that the actor is the current approver
        WorkflowAction.APPROVE.apply(t.status, workflow.capacitiesOf(t, approver));
        LocalDateTime now = LocalDateTime.now();
        TicketApproval current = approvals.current(t).orElse(null);
        if (current != null) {
            current.decision = ApprovalDecision.APPROVED;
            current.decidedAt = now;
            current.note = blankToNull(note);
        }
        TicketApproval next = current == null ? null : approvals.nextWaiting(t).orElse(null);
        if (next != null) {
            next.decision = ApprovalDecision.PENDING;
            t.approver = next.approver;
            t.updatedAt = now;
            timeline.statusChange(t, approver, TicketStatus.PENDING_APPROVAL, TicketStatus.PENDING_APPROVAL,
                    I18n.stored("tl.approved.next", approver.name, current.stage, "~" + current.label,
                            next.approver.name, "~" + next.label));
        } else {
            workflow.transition(t, WorkflowAction.APPROVE, approver,
                    current != null && current.stage > 1
                            ? I18n.stored("tl.approved.finalStage", approver.name, current.stage, "~" + current.label)
                            : I18n.stored("tl.approved.final", approver.name));
        }
        if (note != null && !note.isBlank()) {
            timeline.comment(t, approver, note.trim(), false);
        }
        return t;
    }

    @Transactional
    public Ticket reject(Long ticketId, AppUser approver, String reason) {
        require(reason, I18n.t("error.reject.reasonMissing"));
        Ticket t = get(ticketId);
        TicketApproval current = approvals.current(t).orElse(null);
        workflow.transition(t, WorkflowAction.REJECT, approver, current != null && approvals.countFor(t) > 1
                ? I18n.stored("tl.rejected.stage", approver.name, current.stage, "~" + current.label)
                : I18n.stored("tl.rejected", approver.name));
        if (current != null) {
            current.decision = ApprovalDecision.REJECTED;
            current.decidedAt = LocalDateTime.now();
            current.note = reason.trim();
        }
        approvals.listFor(t.id).stream()
                .filter(a -> a.decision == ApprovalDecision.WAITING)
                .forEach(a -> a.decision = ApprovalDecision.CANCELLED);
        t.rejectionReason = reason.trim();
        timeline.comment(t, approver, I18n.stored("tl.rejectReason", reason.trim()), false);
        return t;
    }

    /** IT actions: take over, resolve, back to queue, reopen. */
    @Transactional
    public Ticket perform(Long ticketId, WorkflowAction action, AppUser actor, String note) {
        Ticket t = get(ticketId);
        if (action.allowedBy.contains(WorkflowAction.Capacity.SYSTEM)
                || action == WorkflowAction.APPROVE || action == WorkflowAction.REJECT) {
            throw new WorkflowException(I18n.t("error.action.notHere"));
        }
        String text = switch (action) {
            case START_WORK -> I18n.stored("tl.startWork", actor.name);
            case RESOLVE -> I18n.stored("tl.resolve", actor.name);
            case BACK_TO_QUEUE -> I18n.stored("tl.backToQueue", actor.name);
            case REOPEN -> I18n.stored("tl.reopen", actor.name);
            default -> I18n.stored("action." + action.name());
        };
        workflow.transition(t, action, actor, text);
        if (action == WorkflowAction.START_WORK) {
            t.assignee = actor;
        }
        if (note != null && !note.isBlank()) {
            timeline.comment(t, actor, note.trim(), false);
        }
        if (action == WorkflowAction.RESOLVE) {
            // same problem solved again and again? -> propose a knowledge article
            kbSuggestions.onResolved(t);
        }
        return t;
    }

    @Transactional
    public Ticket setPriority(Long ticketId, Priority priority, AppUser actor) {
        Ticket t = get(ticketId);
        if (!policy.canWorkOn(t, actor)) {
            throw new ForbiddenException();
        }
        if (t.priority != priority) {
            t.priority = priority;
            timeline.system(t, I18n.stored("tl.priority", actor.name, "@priority." + priority.name()));
        }
        return t;
    }

    // ------------------------------------------------------------------ watchers (Beobachter:innen)

    @Transactional
    public Ticket addWatchers(Long ticketId, AppUser actor, List<Long> userIds) {
        Ticket t = get(ticketId);
        if (!policy.canManageWatchers(t, actor)) {
            throw new ForbiddenException(I18n.t("error.watchers.forbidden"));
        }
        if (userIds == null || userIds.isEmpty()) {
            throw new WorkflowException(I18n.t("error.watchers.empty"));
        }
        List<AppUser> added = addWatchersInternal(t, actor, userIds);
        if (!added.isEmpty()) {
            t.updatedAt = LocalDateTime.now();
        }
        return t;
    }

    @Transactional
    public Ticket removeWatcher(Long ticketId, AppUser actor, Long userId) {
        Ticket t = get(ticketId);
        boolean self = Objects.equals(actor.id, userId);
        if (!self && !policy.canManageWatchers(t, actor)) {
            throw new ForbiddenException(I18n.t("error.watchers.removeForbidden"));
        }
        AppUser user = users.findById(userId);
        if (user != null && watchers.remove(t, user) > 0) {
            timeline.system(t, self
                    ? I18n.stored("tl.watcher.left", user.name)
                    : I18n.stored("tl.watcher.removed", actor.name, user.name));
        }
        return t;
    }

    /** Adds watchers (skipping the creator, inactive users and duplicates) and writes one timeline entry. */
    private List<AppUser> addWatchersInternal(Ticket t, AppUser actor, List<Long> userIds) {
        List<AppUser> added = new ArrayList<>();
        if (userIds == null) {
            return added;
        }
        for (Long id : new LinkedHashSet<>(userIds)) {
            AppUser u = id == null ? null : users.findById(id);
            if (u == null || !u.active || Objects.equals(u.id, t.creator.id) || watchers.isWatching(t, u)) {
                continue;
            }
            TicketWatcher w = new TicketWatcher();
            w.ticket = t;
            w.user = u;
            w.addedBy = actor;
            watchers.persist(w);
            added.add(u);
        }
        if (!added.isEmpty()) {
            String names = String.join(", ", added.stream().map(u -> u.name).toList());
            timeline.system(t, (Objects.equals(actor.id, added.get(0).id) && added.size() == 1)
                    ? I18n.stored("tl.watcher.joined", names)
                    : I18n.stored("tl.watcher.added", actor.name, names));
        }
        return added;
    }

    private Ticket newTicket(TicketType type, AppUser creator) {
        Ticket t = new Ticket();
        t.ticketNumber = tickets.nextTicketNumber();
        t.type = type;
        t.creator = creator;
        t.location = creator.location;
        t.status = TicketStatus.OPEN; // set properly by workflow.route()
        return t;
    }

    static String provisionalTitle(String text) {
        String firstLine = text.trim().split("\\R", 2)[0];
        String sentence = firstLine.split("(?<=[.!?])\\s", 2)[0];
        return trim(sentence, 80);
    }

    private static void require(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new WorkflowException(message);
        }
    }

    private static String trim(String s, int max) {
        String v = s.trim();
        return v.length() <= max ? v : v.substring(0, max - 1).trim() + "…";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
