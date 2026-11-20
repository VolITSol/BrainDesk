package com.elsta.braindesk.resource;

import com.elsta.braindesk.entity.TicketAttachment;
import com.elsta.braindesk.repository.TicketAttachmentRepository;
import com.elsta.braindesk.security.AccessPolicy;
import com.elsta.braindesk.security.CurrentUser;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Path("/attachments")
public class AttachmentResource {

    @Inject
    TicketAttachmentRepository attachments;

    @Inject
    CurrentUser currentUser;

    @Inject
    AccessPolicy policy;

    @GET
    @Path("{id}")
    public Response download(@RestPath Long id, @RestQuery boolean download) {
        TicketAttachment a = attachments.findById(id);
        if (a == null) {
            throw new NotFoundException();
        }
        policy.requireView(a.ticket, currentUser.get());
        boolean inline = !download && a.isImage();
        String encoded = URLEncoder.encode(a.filename, StandardCharsets.UTF_8).replace("+", "%20");
        return Response.ok(a.data, a.contentType)
                .header("Content-Disposition", (inline ? "inline" : "attachment") + "; filename*=UTF-8''" + encoded)
                .header("X-Content-Type-Options", "nosniff")
                // SVG sketches must never execute scripts
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
                .header("Cache-Control", "private, max-age=3600")
                .build();
    }
}
