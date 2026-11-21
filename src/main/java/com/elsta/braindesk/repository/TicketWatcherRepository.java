package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.entity.TicketWatcher;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class TicketWatcherRepository implements PanacheRepository<TicketWatcher> {

    public List<TicketWatcher> listFor(Long ticketId) {
        return list("ticket.id = ?1 order by user.name", ticketId);
    }

    public boolean isWatching(Ticket t, AppUser u) {
        return count("ticket = ?1 and user = ?2", t, u) > 0;
    }

    public long remove(Ticket t, AppUser u) {
        return delete("ticket = ?1 and user = ?2", t, u);
    }
}
