package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.security.AccessPolicy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.util.List;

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

    public record NewTicket(TicketType type, String title, String description, String businessJustification,
                            Priority priority) {
    }

    public Ticket get(Long id) {
        Ticket t = tickets.findById(id);
        if (t == null) {
            throw new NotFoundException("Ticket nicht gefunden");
        }
        return t;
    }

    /** Creates an incident or service request. */
    @Transactional
    public Ticket create(NewTicket input, AppUser creator, List<FileUpload> files) {
        if (input.type() == TicketType.CHANGE_REQUEST) {
            throw new IllegalArgumentException("Change Requests werden über den KI-Assistenten erstellt");
        }
        require(input.title(), "Bitte gib einen kurzen Titel ein.");
        require(input.description(), "Bitte beschreibe kurz dein Anliegen.");
        if (input.type() == TicketType.SERVICE_REQUEST) {
            require(input.businessJustification(), "Bitte beschreibe kurz, wofür du das brauchst – das hilft deiner Führungskraft bei der Freigabe.");
        }

        Ticket t = newTicket(input.type(), creator);
        t.title = trim(input.title(), 200);
        t.description = input.description().trim();
        t.businessJustification = blankToNull(input.businessJustification());
        t.priority = input.priority() == null ? Priority.NORMAL : input.priority();
        tickets.persist(t);
        workflow.route(t);
        attachments.storeAll(t, null, creator, files, AttachmentSource.UPLOAD);
        return t;
    }

    /** Creates a change request draft – the AI agent evaluates it afterwards. */
    @Transactional
    public Ticket createChangeRequest(String text, AppUser creator, List<FileUpload> files, FileUpload sketch) {
        require(text, "Bitte beschreibe in ein paar Sätzen, was dich stört oder was du dir wünschst.");
        Ticket t = newTicket(TicketType.CHANGE_REQUEST, creator);
        t.title = provisionalTitle(text);
        t.description = text.trim();
        tickets.persist(t);
        workflow.route(t);
        attachments.storeAll(t, null, creator, files, AttachmentSource.UPLOAD);
        if (sketch != null) {
            attachments.storeAll(t, null, creator, List.of(sketch), AttachmentSource.SKETCH);
        }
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
            throw new ForbiddenException("Du darfst dieses Ticket nicht kommentieren.");
        }
        boolean hasFiles = files != null && files.stream().anyMatch(f -> f != null && f.size() > 0);
        if ((body == null || body.isBlank()) && !hasFiles) {
            throw new WorkflowException("Bitte schreibe eine Nachricht oder hänge eine Datei an.");
        }
        boolean isInternal = internal && policy.canSeeInternalNotes(author);
        String text = body == null || body.isBlank() ? "(Datei angehängt)" : body.trim();
        TicketComment c = timeline.comment(t, author, text, isInternal);
        attachments.storeAll(t, c.id, author, files, AttachmentSource.UPLOAD);
        t.updatedAt = java.time.LocalDateTime.now();
        return t.type == TicketType.CHANGE_REQUEST
                && t.status == TicketStatus.DRAFT_AI_REVIEW
                && policy.isCreator(t, author)
                && !isInternal;
    }

    @Transactional
    public Ticket approve(Long ticketId, AppUser approver, String note) {
        Ticket t = get(ticketId);
        workflow.transition(t, WorkflowAction.APPROVE, approver,
                approver.name + " hat freigegeben – das Ticket ist jetzt bei der IT");
        if (note != null && !note.isBlank()) {
            timeline.comment(t, approver, note.trim(), false);
        }
        return t;
    }

    @Transactional
    public Ticket reject(Long ticketId, AppUser approver, String reason) {
        require(reason, "Bitte gib eine Begründung für die Ablehnung an.");
        Ticket t = get(ticketId);
        workflow.transition(t, WorkflowAction.REJECT, approver, approver.name + " hat abgelehnt");
        t.rejectionReason = reason.trim();
        timeline.comment(t, approver, "Begründung der Ablehnung: " + reason.trim(), false);
        return t;
    }

    /** IT actions: take over, resolve, back to queue, reopen. */
    @Transactional
    public Ticket perform(Long ticketId, WorkflowAction action, AppUser actor, String note) {
        Ticket t = get(ticketId);
        if (action.allowedBy.contains(WorkflowAction.Capacity.SYSTEM)
                || action == WorkflowAction.APPROVE || action == WorkflowAction.REJECT) {
            throw new WorkflowException("Diese Aktion ist hier nicht erlaubt.");
        }
        String text = switch (action) {
            case START_WORK -> actor.name + " hat das Ticket übernommen";
            case RESOLVE -> actor.name + " hat das Ticket als gelöst markiert";
            case BACK_TO_QUEUE -> actor.name + " hat das Ticket zurück in die Warteschlange gelegt";
            case REOPEN -> actor.name + " hat das Ticket wieder geöffnet";
            default -> action.label;
        };
        workflow.transition(t, action, actor, text);
        if (action == WorkflowAction.START_WORK) {
            t.assignee = actor;
        }
        if (note != null && !note.isBlank()) {
            timeline.comment(t, actor, note.trim(), false);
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
            timeline.system(t, actor.name + " hat die Dringlichkeit auf „" + priority.label + "“ gesetzt");
        }
        return t;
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
