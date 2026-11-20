package com.elsta.braindesk.resource;

import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import io.quarkus.qute.Qute;
import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.hibernate.StaleObjectStateException;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Renders friendly error pages – or, for HTMX requests, a toast message that is swapped into
 * {@code #toast-area}.
 */
public class ErrorMappers {

    private static final Logger LOG = Logger.getLogger(ErrorMappers.class);

    @ServerExceptionMapper
    public Response workflow(WorkflowException e, HttpHeaders headers) {
        return render(422, "Das hat nicht geklappt", e.getMessage(), headers);
    }

    @ServerExceptionMapper({OptimisticLockException.class, StaleObjectStateException.class})
    public Response conflict(Exception e, HttpHeaders headers) {
        return render(409, "Gleichzeitige Änderung",
                "Jemand anderes hat dieses Ticket gerade bearbeitet. Bitte lade die Seite neu und versuche es noch einmal.",
                headers);
    }

    @ServerExceptionMapper
    public Response web(WebApplicationException e, HttpHeaders headers) {
        int status = e.getResponse().getStatus();
        if (status < 400 || isApi(headers)) {
            return e.getResponse();
        }
        String title = switch (status) {
            case 403 -> "Kein Zugriff";
            case 404 -> "Nicht gefunden";
            case 401 -> "Nicht angemeldet";
            default -> "Fehler " + status;
        };
        String message = e.getMessage() != null && !e.getMessage().startsWith("HTTP ") ? e.getMessage()
                : "Die angeforderte Seite ist nicht verfügbar.";
        return render(status, title, message, headers);
    }

    private static boolean isApi(HttpHeaders headers) {
        return headers.getAcceptableMediaTypes().stream()
                .anyMatch(m -> m.isCompatible(MediaType.APPLICATION_JSON_TYPE) && !m.isWildcardType());
    }

    private Response render(int status, String title, String message, HttpHeaders headers) {
        if ("true".equals(headers.getHeaderString("HX-Request"))) {
            String toast = Qute.fmt("""
                    <div class="toast-error flex items-start gap-3 rounded-2xl bg-white shadow-xl ring-1 ring-rose-200 px-5 py-4 max-w-md">
                      <span class="mt-0.5 h-2.5 w-2.5 rounded-full bg-rose-500 shrink-0"></span>
                      <div><p class="font-semibold text-slate-900">{title}</p><p class="text-sm text-slate-600">{message}</p></div>
                    </div>""")
                    .contentType("text/html")
                    .data("title", title)
                    .data("message", message)
                    .render();
            return Response.status(status).entity(toast).type(MediaType.TEXT_HTML_TYPE + ";charset=UTF-8")
                    .header("HX-Retarget", "#toast-area")
                    .header("HX-Reswap", "innerHTML")
                    .build();
        }
        if (status >= 500) {
            LOG.error(message);
        }
        return Response.status(status)
                .entity(Templates.error(status, title, message).render())
                .type(MediaType.TEXT_HTML_TYPE + ";charset=UTF-8")
                .build();
    }
}
