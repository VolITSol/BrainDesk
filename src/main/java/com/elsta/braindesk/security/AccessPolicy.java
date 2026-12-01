package com.elsta.braindesk.security;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Role;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.repository.TicketApprovalRepository;
import com.elsta.braindesk.repository.TicketWatcherRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ForbiddenException;

import java.util.Objects;

/**
 * Central visibility & permission rules (comparable to Redmine's Issue#visible? / editable?).
 */
@ApplicationScoped
public class AccessPolicy {

    @Inject
    TicketApprovalRepository approvals;

    @Inject
    TicketWatcherRepository watchers;

    public boolean canView(Ticket t, AppUser u) {
        return u.role == Role.IT_AGENT || isCreator(t, u) || isApprover(t, u)
                || approvals.involves(t, u) || isWatcher(t, u);
    }

    public boolean canComment(Ticket t, AppUser u) {
        return canView(t, u);
    }

    public boolean canSeeInternalNotes(AppUser u) {
        return u.role == Role.IT_AGENT;
    }

    public boolean canDecideApproval(Ticket t, AppUser u) {
        return isApprover(t, u);
    }

    public boolean canWorkOn(Ticket t, AppUser u) {
        return u.role == Role.IT_AGENT;
    }

    /** Creator, IT and approvers may add / remove watchers; watchers can only remove themselves. */
    public boolean canManageWatchers(Ticket t, AppUser u) {
        return u.role == Role.IT_AGENT || isCreator(t, u) || isApprover(t, u) || approvals.involves(t, u);
    }

    public void requireView(Ticket t, AppUser u) {
        if (!canView(t, u)) {
            throw new ForbiddenException(I18n.t("error.ticket.forbidden"));
        }
    }

    public boolean isCreator(Ticket t, AppUser u) {
        return t.creator != null && Objects.equals(t.creator.id, u.id);
    }

    public boolean isApprover(Ticket t, AppUser u) {
        return t.approver != null && Objects.equals(t.approver.id, u.id);
    }

    public boolean isWatcher(Ticket t, AppUser u) {
        return t.id != null && watchers.isWatching(t, u);
    }
}
