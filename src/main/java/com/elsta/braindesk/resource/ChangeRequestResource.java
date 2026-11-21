package com.elsta.braindesk.resource;

import com.elsta.braindesk.ai.ChangeRequestAiService;
import com.elsta.braindesk.entity.Ticket;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.TicketService;
import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import io.quarkus.qute.TemplateInstance;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.net.URI;
import java.util.List;

/** "Idee / Änderung per KI-Assistent einreichen" – the idiot-proof change request mode. */
@Path("/ideas")
@Produces(MediaType.TEXT_HTML)
public class ChangeRequestResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    TicketService ticketService;

    @Inject
    ChangeRequestAiService aiService;

    @GET
    @Path("new")
    public TemplateInstance form() {
        return Templates.ideaNew(null, "");
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public Object submit(@RestForm String text,
                         @RestForm("files") List<FileUpload> files,
                         @RestForm("sketch") FileUpload sketch,
                         @RestForm("watcherIds") List<Long> watcherIds) {
        Ticket t;
        try {
            t = ticketService.createChangeRequest(text, currentUser.get(), files,
                    sketch != null && sketch.size() > 0 ? sketch : null, watcherIds);
        } catch (WorkflowException e) {
            return Templates.ideaNew(e.getMessage(), text == null ? "" : text);
        }
        aiService.evaluate(t.id);
        return Response.seeOther(URI.create("/tickets/" + t.id + "?created=1")).build();
    }
}
