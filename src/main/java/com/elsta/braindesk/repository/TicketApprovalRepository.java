package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.*;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class TicketApprovalRepository implements PanacheRepository<TicketApproval> {

    public List<TicketApproval> listFor(Long ticketId) {
        return list("ticket.id = ?1 order by stage", ticketId);
    }

    /** The stage currently waiting for a decision. */
    public Optional<TicketApproval> current(Ticket t) {
        return find("ticket = ?1 and decision = ?2 order by stage", t, ApprovalDecision.PENDING).firstResultOptional();
    }

    public Optional<TicketApproval> nextWaiting(Ticket t) {
        return find("ticket = ?1 and decision = ?2 order by stage", t, ApprovalDecision.WAITING).firstResultOptional();
    }

    /** True if the user is (or was) an approver in any stage of the ticket. */
    public boolean involves(Ticket t, AppUser u) {
        return count("ticket = ?1 and approver = ?2", t, u) > 0;
    }

    public long countFor(Ticket t) {
        return count("ticket", t);
    }
}
