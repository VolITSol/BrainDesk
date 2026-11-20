package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.TicketStatus;
import io.quarkus.qute.TemplateData;

import java.util.EnumSet;
import java.util.Set;

import static com.elsta.braindesk.entity.TicketStatus.*;
import static com.elsta.braindesk.service.WorkflowAction.Capacity.*;

/**
 * Declarative state machine of the ticket workflow.
 * <p>
 * Inspired by Redmine's {@code WorkflowRule} (role x old_status -> new_status), but expressed as a
 * compact, type-safe table: every action defines the allowed source statuses, the target status
 * and the capacities (relationship of the actor to the ticket) that may trigger it.
 */
@TemplateData
public enum WorkflowAction {

    /** AI agent finished clarification of a change request -> approval by manager. */
    SUBMIT_FOR_APPROVAL("Zur Freigabe", EnumSet.of(DRAFT_AI_REVIEW), PENDING_APPROVAL, EnumSet.of(SYSTEM)),
    /** Requester has no manager (e.g. a manager themselves) -> approval is implicit. */
    AUTO_APPROVE("Automatisch freigegeben", EnumSet.of(DRAFT_AI_REVIEW, PENDING_APPROVAL), APPROVED, EnumSet.of(SYSTEM)),
    APPROVE("Freigeben", EnumSet.of(PENDING_APPROVAL), APPROVED, EnumSet.of(APPROVER)),
    REJECT("Ablehnen", EnumSet.of(PENDING_APPROVAL), REJECTED, EnumSet.of(APPROVER)),
    START_WORK("Übernehmen", EnumSet.of(OPEN, APPROVED), IN_PROGRESS, EnumSet.of(IT_AGENT)),
    RESOLVE("Als gelöst markieren", EnumSet.of(OPEN, APPROVED, IN_PROGRESS), RESOLVED, EnumSet.of(IT_AGENT)),
    BACK_TO_QUEUE("Zurück in die Warteschlange", EnumSet.of(IN_PROGRESS), OPEN, EnumSet.of(IT_AGENT)),
    REOPEN("Wieder öffnen", EnumSet.of(RESOLVED), OPEN, EnumSet.of(CREATOR, IT_AGENT));

    /** Relationship of the acting party to the ticket. */
    public enum Capacity { CREATOR, APPROVER, IT_AGENT, SYSTEM }

    public final String label;
    public final Set<TicketStatus> from;
    public final TicketStatus to;
    public final Set<Capacity> allowedBy;

    WorkflowAction(String label, Set<TicketStatus> from, TicketStatus to, Set<Capacity> allowedBy) {
        this.label = label;
        this.from = from;
        this.to = to;
        this.allowedBy = allowedBy;
    }

    public String getCode() {
        return name();
    }

    public boolean isAllowed(TicketStatus current, Set<Capacity> capacities) {
        return from.contains(current) && capacities.stream().anyMatch(allowedBy::contains);
    }

    /**
     * Validates the transition and returns the target status.
     *
     * @throws WorkflowException if the action is not allowed in the current status / capacity
     */
    public TicketStatus apply(TicketStatus current, Set<Capacity> capacities) {
        if (!from.contains(current)) {
            throw new WorkflowException("Aktion „%s“ ist im Status „%s“ nicht möglich.".formatted(label, current.label));
        }
        if (capacities.stream().noneMatch(allowedBy::contains)) {
            throw new WorkflowException("Du darfst die Aktion „%s“ bei diesem Ticket nicht ausführen.".formatted(label));
        }
        return to;
    }
}
