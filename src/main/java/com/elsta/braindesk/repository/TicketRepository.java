package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.*;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Parameters;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Year;
import java.util.*;

@ApplicationScoped
public class TicketRepository implements PanacheRepository<Ticket> {

    public Optional<Ticket> findByNumber(String ticketNumber) {
        return find("ticketNumber", ticketNumber).firstResultOptional();
    }

    /** Next human-readable ticket number, e.g. ELSTA-2026-0005. */
    public String nextTicketNumber() {
        Number next = (Number) getEntityManager().createNativeQuery("SELECT nextval('ticket_number_seq')")
                .getSingleResult();
        return "ELSTA-%d-%04d".formatted(Year.now().getValue(), next.longValue());
    }

    /** "Mine" = created by the user or watched by the user. */
    private static final String MINE = "(creator = ?1 or id in (select w.ticket.id from TicketWatcher w where w.user = ?1))";

    public List<Ticket> listByCreator(AppUser creator, boolean openOnly, int limit) {
        String q = openOnly
                ? MINE + " and status not in (?2) order by updatedAt desc"
                : MINE + " order by updatedAt desc";
        var query = openOnly
                ? find(q, creator, List.of(TicketStatus.RESOLVED, TicketStatus.REJECTED))
                : find(q, creator);
        return query.page(0, limit).list();
    }

    public List<Ticket> pendingApprovalsFor(AppUser approver) {
        return list("approver = ?1 and status = ?2 order by createdAt", approver, TicketStatus.PENDING_APPROVAL);
    }

    public List<Ticket> decidedBy(AppUser approver, int limit) {
        // decided in any stage of an approval chain, or (older tickets without chain) last approver
        return find("(id in (select a.ticket.id from TicketApproval a where a.approver = ?1 and a.decision in ?2))"
                        + " or (approver = ?1 and status not in ?3) order by updatedAt desc",
                approver, List.of(ApprovalDecision.APPROVED, ApprovalDecision.REJECTED),
                List.of(TicketStatus.PENDING_APPROVAL, TicketStatus.DRAFT_AI_REVIEW)).page(0, limit).list();
    }

    public long countPendingApprovals(AppUser approver) {
        return count("approver = ?1 and status = ?2", approver, TicketStatus.PENDING_APPROVAL);
    }

    /** Ticket list with optional filters (IT queue / search). */
    public List<Ticket> search(TicketFilter f) {
        StringBuilder q = new StringBuilder("1 = 1");
        Parameters p = new Parameters();
        if (f.creator() != null) {
            q.append(" and (creator = :creator or id in (select w.ticket.id from TicketWatcher w where w.user = :creator))");
            p.and("creator", f.creator());
        }
        if (f.statuses() != null && !f.statuses().isEmpty()) {
            q.append(" and status in :statuses");
            p.and("statuses", f.statuses());
        }
        if (f.type() != null) {
            q.append(" and type = :type");
            p.and("type", f.type());
        }
        if (f.location() != null) {
            q.append(" and location = :location");
            p.and("location", f.location());
        }
        if (f.assignee() != null) {
            q.append(" and assignee = :assignee");
            p.and("assignee", f.assignee());
        }
        if (f.text() != null && !f.text().isBlank()) {
            q.append(" and (lower(title) like :text or lower(ticketNumber) like :text or lower(description) like :text)");
            p.and("text", "%" + f.text().toLowerCase(Locale.ROOT).trim() + "%");
        }
        q.append(" order by priority asc, updatedAt desc");
        return find(q.toString(), p).page(0, 200).list();
    }

    public Map<TicketStatus, Long> countByStatus() {
        Map<TicketStatus, Long> counts = new EnumMap<>(TicketStatus.class);
        for (TicketStatus s : TicketStatus.values()) {
            counts.put(s, 0L);
        }
        getEntityManager()
                .createQuery("select t.status, count(t) from Ticket t group by t.status", Object[].class)
                .getResultList()
                .forEach(row -> counts.put((TicketStatus) row[0], (Long) row[1]));
        return counts;
    }

    public record TicketFilter(AppUser creator, Collection<TicketStatus> statuses, TicketType type,
                               Location location, AppUser assignee, String text) {
    }
}
