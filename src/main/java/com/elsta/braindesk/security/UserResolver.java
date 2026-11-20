package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.AppUser;
import io.vertx.core.http.HttpServerRequest;

import java.util.Optional;

/**
 * Strategy that maps an incoming HTTP request to a BrainDesk user.
 * <p>
 * Today: {@link MockUserResolver} (cookie based user switcher).
 * Later: an OIDC/Entra-ID implementation reads the verified {@code SecurityIdentity}
 * (claims {@code oid} / {@code preferred_username}) and maps it via
 * {@code AppUserRepository#findByExternalId} or {@code #findByEmail}. Roles can then be
 * derived from Entra app roles or groups. Nothing else in the application has to change,
 * because all code depends only on {@link CurrentUser}.
 */
public interface UserResolver {

    Optional<AppUser> resolve(HttpServerRequest request);
}
