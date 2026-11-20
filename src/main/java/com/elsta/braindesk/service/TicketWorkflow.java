package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.security.AccessPolicy;
import com.elsta.braindesk.service.WorkflowAction.Capacity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Executes workflow transitions and writes the audit trail (status change entries in the timeline).
 */
@ApplicationScoped
public class TicketWorkflow {

    @Inject
    AccessPolicy policy;

    @Inject
    TimelineService timeline;

    public Set<Capacity> capacitiesOf(Ticket t, AppUser actor) {
        if (actor == null) {
            return EnumSet.of(Capacity.SYSTEM);
        }
        Set<Capacity> caps = EnumSet.noneOf(Capacity.class);
        if (policy.isCreator(t, actor)) caps.add(Capacity.CREATOR);
        if (policy.isApprover(t, actor)) caps.add(Capacity.APPROVER);
        if (actor.role == Role.IT_AGENT) caps.add(Capacity.IT_AGENT);
        return caps;
    }

    /** Actions the given user can currently perform (used to render buttons). */
    public List<WorkflowAction> availableActions(Ticket t, AppUser actor) {
        Set<Capacity> caps = capacitiesOf(t, actor);
        return Arrays.stream(WorkflowAction.values())
                .filter(a -> !a.allowedBy.contains(Capacity.SYSTEM))
                .filter(a -> a.isAllowed(t.status, caps))
                .toList();
    }

    /**
     * Performs a transition.
     *
     * @param actor null = system / AI agent
     * @param note  human readable text for the audit trail
     */
    public void transition(Ticket t, WorkflowAction action, AppUser actor, String note) {
        TicketStatus old = t.status;
        TicketStatus target = action.apply(old, capacitiesOf(t, actor));
        t.status = target;
        LocalDateTime now = LocalDateTime.now();
        switch (target) {
            case APPROVED -> t.approvedAt = now;
            case RESOLVED -> t.resolvedAt = now;
            case OPEN -> t.resolvedAt = null;
            default -> { }
        }
        timeline.statusChange(t, actor, old, target, note);
    }

    /** Initial routing of a new ticket according to its type. */
    public void route(Ticket t) {
        switch (t.type) {
            case INCIDENT -> {
                t.status = TicketStatus.OPEN;
                timeline.statusChange(t, null, null, TicketStatus.OPEN, "Störung gemeldet – die IT wurde informiert");
            }
            case SERVICE_REQUEST -> {
                t.status = TicketStatus.PENDING_APPROVAL;
                AppUser manager = t.creator.manager;
                if (manager != null) {
                    t.approver = manager;
                    timeline.statusChange(t, null, null, TicketStatus.PENDING_APPROVAL,
                            "Anfrage erstellt – Freigabe bei " + manager.name + " angefragt");
                } else {
                    timeline.statusChange(t, null, null, TicketStatus.PENDING_APPROVAL, "Anfrage erstellt");
                    transition(t, WorkflowAction.AUTO_APPROVE, null,
                            "Keine Führungskraft hinterlegt (Antragsteller:in ist selbst Führungskraft) – automatisch freigegeben");
                }
            }
            case CHANGE_REQUEST -> {
                t.status = TicketStatus.DRAFT_AI_REVIEW;
                timeline.statusChange(t, null, null, TicketStatus.DRAFT_AI_REVIEW,
                        "Idee eingereicht – der KI-Assistent prüft die Anfrage");
            }
        }
    }

    /** Called once the AI agent considers a change request complete. */
    public void submitForApproval(Ticket t) {
        AppUser manager = t.creator.manager;
        if (manager != null) {
            t.approver = manager;
            transition(t, WorkflowAction.SUBMIT_FOR_APPROVAL, null, "Freigabe bei " + manager.name + " angefragt");
        } else {
            transition(t, WorkflowAction.AUTO_APPROVE, null,
                    "Keine Führungskraft hinterlegt – automatisch freigegeben und an die IT übergeben");
        }
    }
}
