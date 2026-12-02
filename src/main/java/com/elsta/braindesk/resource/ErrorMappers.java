package com.elsta.braindesk.resource;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.security.AccountException;
import com.elsta.braindesk.security.CurrentUser;
import com.elsta.braindesk.service.WorkflowException;
import com.elsta.braindesk.web.Templates;
import io.quarkus.qute.Qute;
import io.quarkus.runtime.BlockingOperationControl;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.infrastructure.Infrastructure;
import jakarta.inject.Inject;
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

    @Inject
    CurrentUser currentUser;

    @ServerExceptionMapper
    public Response workflow(WorkflowException e, HttpHeaders headers) {
        return render(422, I18n.t("error.title.failed"), e.getMessage(), headers);
    }

    @ServerExceptionMapper({OptimisticLockException.class, StaleObjectStateException.class})
    public Response conflict(Exception e, HttpHeaders headers) {
        return render(409, I18n.t("error.title.conflict"), I18n.t("error.conflict"), headers);
    }

    /** No BrainDesk account behind a valid Entra login: page without navbar (there is no current user). */
    @ServerExceptionMapper
    public Response account(AccountException e, HttpHeaders headers) {
        if (isApi(headers)) {
            return Response.status(403).entity(e.getMessage()).type(MediaType.TEXT_PLAIN_TYPE).build();
        }
        return Response.status(403)
                .entity(Templates.loggedOut(e.getMessage()).render())
                .type(MediaType.TEXT_HTML_TYPE + ";charset=UTF-8")
                .build();
    }

    /**
     * Unmatched URLs (404) are mapped on the IO thread; the error page needs the current user from the database,
     * so it is rendered on a worker thread in that case.
     */
    @ServerExceptionMapper
    public Uni<Response> web(WebApplicationException e, HttpHeaders headers) {
        if (BlockingOperationControl.isBlockingAllowed()) {
            return Uni.createFrom().item(webResponse(e, headers));
        }
        return Uni.createFrom().item(() -> webResponse(e, headers))
                .runSubscriptionOn(Infrastructure.getDefaultWorkerPool());
    }

    private Response webResponse(WebApplicationException e, HttpHeaders headers) {
        int status = e.getResponse().getStatus();
        if (status < 400 || isApi(headers)) {
            return e.getResponse();
        }
        String title = switch (status) {
            case 403 -> I18n.t("error.title.403");
            case 404 -> I18n.t("error.title.404");
            case 401 -> I18n.t("error.title.401");
            default -> I18n.t("error.title.other", status);
        };
        String message = e.getMessage() != null && !e.getMessage().startsWith("HTTP ") ? e.getMessage()
                : I18n.t("error.pageUnavailable");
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
        try {
            currentUser.get(); // the error page shows the navbar, which needs a user
        } catch (AccountException e) {
            return account(e, headers);
        }
        return Response.status(status)
                .entity(Templates.error(status, title, message).render())
                .type(MediaType.TEXT_HTML_TYPE + ";charset=UTF-8")
                .build();
    }
}
