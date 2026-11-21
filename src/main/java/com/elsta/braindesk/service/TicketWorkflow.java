package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.TicketApprovalRepository;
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

    @Inject
    AppUserRepository users;

    @Inject
    TicketApprovalRepository approvals;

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
        route(t, null);
    }

    /**
     * Initial routing of a new ticket according to its type.
     *
     * @param departmentHead Abteilungsleitung chosen in an on-/offboarding form (stage 1), otherwise null
     */
    public void route(Ticket t, AppUser departmentHead) {
        switch (t.type) {
            case INCIDENT -> {
                t.status = TicketStatus.OPEN;
                timeline.statusChange(t, null, null, TicketStatus.OPEN, "Störung gemeldet – die IT wurde informiert");
            }
            case SERVICE_REQUEST -> {
                t.status = TicketStatus.PENDING_APPROVAL;
                List<Stage> chain = approvalChain(t, departmentHead);
                if (!chain.isEmpty()) {
                    startChain(t, chain);
                    timeline.statusChange(t, null, null, TicketStatus.PENDING_APPROVAL,
                            "Anfrage erstellt – " + describe(chain));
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
        List<Stage> chain = approvalChain(t, null);
        if (!chain.isEmpty()) {
            startChain(t, chain);
            transition(t, WorkflowAction.SUBMIT_FOR_APPROVAL, null, describe(chain));
        } else {
            transition(t, WorkflowAction.AUTO_APPROVE, null,
                    "Keine Führungskraft hinterlegt – automatisch freigegeben und an die IT übergeben");
        }
    }

    // ------------------------------------------------------------------ approval chain

    /** One stage of the approval chain before it is persisted. */
    public record Stage(String label, AppUser approver) {
    }

    /**
     * On-/offboarding: Abteilungsleitung (stage 1) → Geschäftsführung (stage 2).
     * Everything else: the requester's manager. Stages the requester would approve themselves are skipped.
     */
    List<Stage> approvalChain(Ticket t, AppUser departmentHead) {
        List<Stage> stages = new ArrayList<>();
        if (t.requestCategory != null && t.requestCategory.twoStageApproval) {
            if (departmentHead != null) {
                stages.add(new Stage("Abteilungsleitung", departmentHead));
            }
            users.findManagingDirector().ifPresent(gf -> stages.add(new Stage("Geschäftsführung", gf)));
        } else if (t.creator.manager != null) {
            stages.add(new Stage("Führungskraft", t.creator.manager));
        }
        List<Stage> result = new ArrayList<>();
        for (Stage s : stages) {
            boolean self = Objects.equals(s.approver().id, t.creator.id);
            boolean duplicate = result.stream().anyMatch(r -> Objects.equals(r.approver().id, s.approver().id));
            if (!self && !duplicate) {
                result.add(s);
            }
        }
        return result;
    }

    private void startChain(Ticket t, List<Stage> chain) {
        for (int i = 0; i < chain.size(); i++) {
            TicketApproval a = new TicketApproval();
            a.ticket = t;
            a.stage = i + 1;
            a.label = chain.get(i).label();
            a.approver = chain.get(i).approver();
            a.decision = i == 0 ? ApprovalDecision.PENDING : ApprovalDecision.WAITING;
            approvals.persist(a);
        }
        t.approver = chain.get(0).approver();
    }

    private static String describe(List<Stage> chain) {
        Stage first = chain.get(0);
        if (chain.size() == 1) {
            return "Freigabe bei " + first.approver().name + " angefragt";
        }
        StringBuilder sb = new StringBuilder("Freigabe in " + chain.size() + " Stufen: ");
        for (int i = 0; i < chain.size(); i++) {
            Stage s = chain.get(i);
            sb.append(i == 0 ? "" : " → ").append(s.approver().name).append(" (").append(s.label()).append(')');
        }
        return sb.toString();
    }
}
