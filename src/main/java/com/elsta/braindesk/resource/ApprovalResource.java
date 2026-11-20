package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.repository.TicketRepository;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.TicketService;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestHeader;
import org.jboss.resteasy.reactive.RestPath;

/** "Meine Freigaben" for managers – one-click approve / reject. */
@Path("/approvals")
@Produces(MediaType.TEXT_HTML)
public class ApprovalResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketRepository tickets;

    @Inject
    TicketService ticketService;

    @GET
    public TemplateInstance list() {
        AppUser me = currentUser.get();
        return Templates.approvals(new Views.ApprovalsView(tickets.pendingApprovalsFor(me), tickets.decidedBy(me, 10)));
    }

    @POST
    @Path("{id}/approve")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object approve(@RestPath Long id, @RestForm String note, @RestForm String from,
                          @RestHeader("HX-Request") String hx) {
        Ticket t = ticketService.approve(id, currentUser.get(), note);
        return respond(t, from, hx);
    }

    @POST
    @Path("{id}/reject")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Object reject(@RestPath Long id, @RestForm String reason, @RestForm String from,
                         @RestHeader("HX-Request") String hx) {
        Ticket t = ticketService.reject(id, currentUser.get(), reason);
        return respond(t, from, hx);
    }

    /** From the approvals list (HTMX) we swap the card in place, from the detail page we reload. */
    private Object respond(Ticket t, String from, String hx) {
        if ("true".equals(hx) && "list".equals(from)) {
            return Templates.approvalDecided(t);
        }
        return TicketResource.redirect(hx, "list".equals(from) ? "/approvals" : "/tickets/" + t.id);
    }
}
