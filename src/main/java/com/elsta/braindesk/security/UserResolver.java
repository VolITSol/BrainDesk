package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.AppUser;
import io.vertx.core.http.HttpServerRequest;

import java.util.Optional;

/**
 * Strategy that maps an incoming HTTP request to a BrainDesk user:
 * {@link MockUserResolver} (demo user switcher) or {@link EntraUserResolver} (Microsoft Entra ID),
 * selected by {@link AuthSettings}. All other code depends only on {@link CurrentUser}.
 */
public interface UserResolver {

    Optional<AppUser> resolve(HttpServerRequest request);
}
