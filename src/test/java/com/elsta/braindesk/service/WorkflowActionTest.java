package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.TicketStatus;
import com.elsta.braindesk.service.WorkflowAction.Capacity;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.*;

class WorkflowActionTest {

    @Test
    void approverCanApprovePendingTicket() {
        assertEquals(TicketStatus.APPROVED,
                WorkflowAction.APPROVE.apply(TicketStatus.PENDING_APPROVAL, EnumSet.of(Capacity.APPROVER)));
    }

    @Test
    void creatorCannotApproveOwnTicket() {
        assertThrows(WorkflowException.class,
                () -> WorkflowAction.APPROVE.apply(TicketStatus.PENDING_APPROVAL, EnumSet.of(Capacity.CREATOR)));
    }

    @Test
    void itCannotApproveOnBehalfOfManager() {
        assertThrows(WorkflowException.class,
                () -> WorkflowAction.APPROVE.apply(TicketStatus.PENDING_APPROVAL, EnumSet.of(Capacity.IT_AGENT)));
    }

    @Test
    void itCannotStartWorkBeforeApproval() {
        assertFalse(WorkflowAction.START_WORK.isAllowed(TicketStatus.PENDING_APPROVAL, EnumSet.of(Capacity.IT_AGENT)));
        assertTrue(WorkflowAction.START_WORK.isAllowed(TicketStatus.APPROVED, EnumSet.of(Capacity.IT_AGENT)));
        assertTrue(WorkflowAction.START_WORK.isAllowed(TicketStatus.OPEN, EnumSet.of(Capacity.IT_AGENT)));
    }

    @Test
    void onlySystemMovesChangeRequestOutOfAiReview() {
        assertThrows(WorkflowException.class, () -> WorkflowAction.SUBMIT_FOR_APPROVAL
                .apply(TicketStatus.DRAFT_AI_REVIEW, EnumSet.of(Capacity.CREATOR, Capacity.IT_AGENT)));
        assertEquals(TicketStatus.PENDING_APPROVAL, WorkflowAction.SUBMIT_FOR_APPROVAL
                .apply(TicketStatus.DRAFT_AI_REVIEW, EnumSet.of(Capacity.SYSTEM)));
    }

    @Test
    void rejectedIsTerminal() {
        for (WorkflowAction a : WorkflowAction.values()) {
            assertFalse(a.from.contains(TicketStatus.REJECTED), a + " must not start from REJECTED");
        }
    }

    @Test
    void creatorCanReopenResolvedTicket() {
        assertEquals(TicketStatus.OPEN, WorkflowAction.REOPEN.apply(TicketStatus.RESOLVED, EnumSet.of(Capacity.CREATOR)));
    }
}
