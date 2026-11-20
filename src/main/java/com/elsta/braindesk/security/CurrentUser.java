package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Role;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.repository.TicketRepository;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.ws.rs.NotAuthorizedException;

import java.util.List;

/**
 * The user of the current request. Accessible in templates via {@code {inject:currentUser...}}.
 */
@Named("currentUser")
@RequestScoped
public class CurrentUser {

    @Inject
    HttpServerRequest request;

    @Inject
    UserResolver resolver;

    @Inject
    AppUserRepository users;

    @Inject
    TicketRepository tickets;

    private AppUser user;
    private Long pendingApprovals;

    public AppUser get() {
        if (user == null) {
            user = resolver.resolve(request)
                    .orElseThrow(() -> new NotAuthorizedException("Kein Benutzer angemeldet", "Bearer"));
        }
        return user;
    }

    public AppUser getUser() {
        return get();
    }

    public Role getRole() {
        return get().role;
    }

    public boolean isItAgent() {
        return get().role == Role.IT_AGENT;
    }

    public boolean isApprover() {
        return get().role == Role.APPROVER;
    }

    public long getPendingApprovals() {
        if (pendingApprovals == null) {
            pendingApprovals = isApprover() ? tickets.countPendingApprovals(get()) : 0L;
        }
        return pendingApprovals;
    }

    /** Users offered in the demo user switcher. */
    public List<AppUser> getSwitchableUsers() {
        return users.listActive();
    }
}
