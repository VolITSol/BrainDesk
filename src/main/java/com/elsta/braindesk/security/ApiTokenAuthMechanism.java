package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.ApiToken;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.identity.request.BaseAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.quarkus.vertx.http.runtime.security.HttpCredentialTransport;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Set;

/**
 * Authenticates {@code Authorization: Bearer bd_…} with a personal access token ({@link ApiTokens}).
 * Runs before the Entra ID login; requests without such a token are left to the other mechanisms.
 * The resulting identity carries the user id – {@link CurrentUser} picks it up from there.
 */
@ApplicationScoped
public class ApiTokenAuthMechanism implements HttpAuthenticationMechanism {

    public static final String ATTR_USER_ID = "braindesk.token.userId";
    public static final String ATTR_TOKEN_ID = "braindesk.token.id";
    public static final String ATTR_TOKEN_NAME = "braindesk.token.name";
    public static final String ATTR_CAN_WRITE = "braindesk.token.canWrite";
    public static final String ATTR_LANG = "braindesk.token.lang";

    private static final String BEARER = "Bearer ";

    /** Paths whose clients expect a plain 401 (not a login redirect) without a valid token. */
    static boolean isMachinePath(String path) {
        return path != null && (path.equals("/mcp") || path.startsWith("/mcp/") || path.startsWith("/api/"));
    }

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        String header = context.request().getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return Uni.createFrom().optional(java.util.Optional.empty());
        }
        String token = header.substring(BEARER.length()).trim();
        if (!token.startsWith(ApiTokens.PREFIX)) {
            return Uni.createFrom().optional(java.util.Optional.empty()); // e.g. an Entra access token
        }
        return identityProviderManager.authenticate(new Request(token));
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        if (!isMachinePath(context.normalizedPath())) {
            return Uni.createFrom().nullItem(); // browser pages: Entra login redirect
        }
        return Uni.createFrom().item(new ChallengeData(401, "WWW-Authenticate", "Bearer realm=\"BrainDesk\""));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of(Request.class);
    }

    @Override
    public Uni<HttpCredentialTransport> getCredentialTransport(RoutingContext context) {
        return Uni.createFrom().item(new HttpCredentialTransport(HttpCredentialTransport.Type.AUTHORIZATION, "bearer"));
    }

    @Override
    public int getPriority() {
        return 3000; // before the OIDC mechanism
    }

    /** Clear-text token from the Authorization header. */
    public static final class Request extends BaseAuthenticationRequest {
        final String token;

        Request(String token) {
            this.token = token;
        }
    }

    /** Checks the token against the database (blocking, own transaction). */
    @ApplicationScoped
    @Priority(1)
    public static class Provider implements IdentityProvider<Request> {

        @Inject
        ApiTokens tokens;

        @Override
        public Class<Request> getRequestType() {
            return Request.class;
        }

        @Override
        public Uni<SecurityIdentity> authenticate(Request request, AuthenticationRequestContext context) {
            return context.runBlocking(() -> {
                Snapshot s = QuarkusTransaction.requiringNew().call(() -> tokens.verify(request.token)
                        .map(Snapshot::of).orElse(null));
                if (s == null) {
                    throw new AuthenticationFailedException("Zugangsschlüssel ungültig, abgelaufen oder widerrufen");
                }
                return QuarkusSecurityIdentity.builder()
                        .setPrincipal(new QuarkusPrincipal(s.email))
                        .addAttribute(ATTR_USER_ID, s.userId)
                        .addAttribute(ATTR_TOKEN_ID, s.tokenId)
                        .addAttribute(ATTR_TOKEN_NAME, s.name)
                        .addAttribute(ATTR_CAN_WRITE, s.canWrite)
                        .addAttribute(ATTR_LANG, s.lang)
                        .build();
            });
        }

        private record Snapshot(long userId, String email, long tokenId, String name, boolean canWrite, String lang) {
            static Snapshot of(ApiToken t) {
                return new Snapshot(t.user.id, t.user.email, t.id, t.name, t.canWrite, t.getLanguage().code);
            }
        }
    }
}
