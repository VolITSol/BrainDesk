package com.elsta.braindesk.resource;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.security.ApiTokens;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import com.elsta.braindesk.web.Views;
import io.quarkus.qute.TemplateInstance;
import io.vertx.core.http.HttpServerRequest;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.RestPath;

import java.net.URI;

/**
 * "Zugang für KI-Assistenten": every person creates and revokes their own personal access tokens for the MCP
 * interface. Not reachable with a token itself – a token cannot create further tokens.
 */
@Path("/account/tokens")
@Produces(MediaType.TEXT_HTML)
public class AccessTokenResource {

    @Inject
    CurrentUser currentUser;

    @Inject
    ApiTokens tokens;

    @Inject
    HttpServerRequest request;

    /** e.g. https://braindesk.elsta.com (env BRAINDESK_PUBLIC_URL); empty = relative links / request host */
    @ConfigProperty(name = "braindesk.public-url")
    java.util.Optional<String> publicUrl;

    @GET
    public TemplateInstance list() {
        requireBrowser();
        return page(null, null, null, "");
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public TemplateInstance create(@RestForm String name, @RestForm String access, @RestForm Integer days) {
        requireBrowser();
        try {
            ApiTokens.Created c = tokens.create(currentUser.get(), name, "write".equals(access),
                    days == null ? 90 : days, I18n.lang().code);
            return page(c, c.token(), null, "");
        } catch (WorkflowException e) {
            return page(null, null, e.getMessage(), name == null ? "" : name);
        }
    }

    @POST
    @Path("{id}/revoke")
    public Response revoke(@RestPath Long id) {
        requireBrowser();
        tokens.revoke(currentUser.get(), id);
        return Response.seeOther(URI.create("/account/tokens")).build();
    }

    private TemplateInstance page(ApiTokens.Created created, String newToken, String error, String name) {
        return Templates.accessTokens(new Views.AccessTokensView(tokens.listFor(currentUser.get()),
                created == null ? null : created.entity(), newToken, error, name, mcpUrl(), ApiTokens.LIFETIMES));
    }

    private void requireBrowser() {
        if (currentUser.viaToken()) {
            throw new ForbiddenException(I18n.t("error.token.notWithToken"));
        }
    }

    /** Public address of the MCP endpoint, for the setup instructions on the page. */
    private String mcpUrl() {
        String base = publicUrl.orElse("").trim();
        if (base.isEmpty()) {
            String scheme = request.scheme();
            String host = request.getHeader("X-Forwarded-Host");
            if (host == null || host.isBlank()) {
                host = request.getHeader("Host");
            }
            if (host == null || host.isBlank()) {
                host = "localhost:8080";
            }
            base = scheme + "://" + host;
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/mcp";
    }
}
