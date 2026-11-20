package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.TicketComment;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class TicketCommentRepository implements PanacheRepository<TicketComment> {

    public List<TicketComment> timeline(Long ticketId, boolean includeInternal) {
        return includeInternal
                ? list("ticket.id = ?1 order by createdAt, id", ticketId)
                : list("ticket.id = ?1 and internal = false order by createdAt, id", ticketId);
    }
}
