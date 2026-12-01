package com.elsta.braindesk.service;

import com.elsta.braindesk.i18n.I18n;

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
    SUBMIT_FOR_APPROVAL(EnumSet.of(DRAFT_AI_REVIEW), PENDING_APPROVAL, EnumSet.of(SYSTEM)),
    /** Requester has no manager (e.g. a manager themselves) -> approval is implicit. */
    AUTO_APPROVE(EnumSet.of(DRAFT_AI_REVIEW, PENDING_APPROVAL), APPROVED, EnumSet.of(SYSTEM)),
    APPROVE(EnumSet.of(PENDING_APPROVAL), APPROVED, EnumSet.of(APPROVER)),
    REJECT(EnumSet.of(PENDING_APPROVAL), REJECTED, EnumSet.of(APPROVER)),
    START_WORK(EnumSet.of(OPEN, APPROVED), IN_PROGRESS, EnumSet.of(IT_AGENT)),
    RESOLVE(EnumSet.of(OPEN, APPROVED, IN_PROGRESS), RESOLVED, EnumSet.of(IT_AGENT)),
    BACK_TO_QUEUE(EnumSet.of(IN_PROGRESS), OPEN, EnumSet.of(IT_AGENT)),
    REOPEN(EnumSet.of(RESOLVED), OPEN, EnumSet.of(CREATOR, IT_AGENT));

    /** Relationship of the acting party to the ticket. */
    public enum Capacity { CREATOR, APPROVER, IT_AGENT, SYSTEM }

    public final Set<TicketStatus> from;
    public final TicketStatus to;
    public final Set<Capacity> allowedBy;

    WorkflowAction(Set<TicketStatus> from, TicketStatus to, Set<Capacity> allowedBy) {
        this.from = from;
        this.to = to;
        this.allowedBy = allowedBy;
    }

    /** Translated label (key action.NAME). */
    public String getLabel() {
        return I18n.t("action." + name());
    }

    /** Constant name, handy for comparisons in templates. */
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
            throw new WorkflowException(I18n.t("error.action.wrongStatus", getLabel(), current.getLabel()));
        }
        if (capacities.stream().noneMatch(allowedBy::contains)) {
            throw new WorkflowException(I18n.t("error.action.notAllowed", getLabel()));
        }
        return to;
    }
}
