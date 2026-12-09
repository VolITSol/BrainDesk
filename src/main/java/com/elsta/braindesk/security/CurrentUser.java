package com.elsta.braindesk.security;

import com.elsta.braindesk.i18n.I18n;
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
    AuthSettings auth;

    @Inject
    MockUserResolver mockResolver;

    @Inject
    EntraUserResolver entraResolver;

    @Inject
    AppUserRepository users;

    @Inject
    TicketRepository tickets;

    private AppUser user;
    private Long pendingApprovals;
    private Long kbMaintenance;

    @Inject
    com.elsta.braindesk.knowledge.KbSuggestionService kbSuggestions;

    @Inject
    com.elsta.braindesk.knowledge.ArticleHealthService articleHealth;

    @Inject
    SpaceAccess spaceAccess;

    @Inject
    com.elsta.braindesk.knowledge.SpaceService spaceService;

    @Inject
    io.quarkus.security.identity.SecurityIdentity identity;

    public AppUser get() {
        if (user == null && viaToken()) {
            // personal access token (MCP / API): the token decides who is acting – never the cookie / session
            AppUser u = users.findById((Long) identity.getAttribute(ApiTokenAuthMechanism.ATTR_USER_ID));
            if (u == null || !u.active) {
                throw new NotAuthorizedException(I18n.t("error.user.notLoggedIn"), "Bearer");
            }
            user = u;
        }
        if (user == null) {
            UserResolver resolver = auth.isEntra() ? entraResolver : mockResolver;
            user = resolver.resolve(request)
                    .orElseThrow(() -> new NotAuthorizedException(I18n.t("error.user.notLoggedIn"), "Bearer"));
        }
        return user;
    }

    /** Is the request authenticated with a personal access token (another AI assistant or an integration)? */
    public boolean viaToken() {
        return identity != null && !identity.isAnonymous()
                && identity.getAttribute(ApiTokenAuthMechanism.ATTR_USER_ID) != null;
    }

    /** With a token: may the assistant create tickets and comment, or only read? */
    public boolean tokenCanWrite() {
        return viaToken() && Boolean.TRUE.equals(identity.getAttribute(ApiTokenAuthMechanism.ATTR_CAN_WRITE));
    }

    /** Name the person gave the token (e.g. "Claude Desktop"), null without token. */
    public String tokenName() {
        return viaToken() ? identity.getAttribute(ApiTokenAuthMechanism.ATTR_TOKEN_NAME) : null;
    }

    /** Language chosen when the token was created, null without token. */
    public com.elsta.braindesk.i18n.Lang tokenLang() {
        return viaToken() ? com.elsta.braindesk.i18n.Lang.parse(identity.getAttribute(ApiTokenAuthMechanism.ATTR_LANG)) : null;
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

    /**
     * Editorial teams: articles in their spaces that need a review, plus (IT editors) open drafts from resolved
     * tickets – the "Wissenspflege" badge.
     */
    public long getKbMaintenance() {
        if (kbMaintenance == null) {
            var spacesWithEdit = spaceAccess.viewer().spacesWith(com.elsta.braindesk.entity.SpaceRole.EDITOR);
            long n = articleHealth.countNeedingReview(spacesWithEdit);
            if (spaceAccess.editorOf(spaceService.itSpace())) {
                n += kbSuggestions.countOpen();
            }
            kbMaintenance = n;
        }
        return kbMaintenance;
    }

    /** Managers selectable as Abteilungsleitung in request forms. */
    public List<AppUser> getApprovers() {
        return users.listApprovers();
    }

    /** Geschäftsführung (approval stage 2 for on-/offboarding), null if none configured. */
    public AppUser getManagingDirector() {
        return users.findManagingDirector().orElse(null);
    }

    /** Everybody except the current user – candidates for the watcher picker. */
    public List<AppUser> getOtherUsers() {
        return users.listActiveByName().stream().filter(u -> !u.id.equals(get().id)).toList();
    }

    /** Users offered in the demo user switcher (empty with Entra ID login). */
    public List<AppUser> getSwitchableUsers() {
        return auth.isMock() ? users.listActive() : List.of();
    }
}
