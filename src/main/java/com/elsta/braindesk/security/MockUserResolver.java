package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.repository.AppUserRepository;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Optional;

/**
 * Development / demo authentication: the user is selected via the user switcher in the navbar
 * and stored in a cookie. Replace with an OIDC based resolver for production.
 */
@ApplicationScoped
public class MockUserResolver implements UserResolver {

    public static final String COOKIE = "braindesk_user";

    @Inject
    AppUserRepository users;

    @ConfigProperty(name = "braindesk.auth.default-user-email")
    String defaultEmail;

    @Override
    public Optional<AppUser> resolve(HttpServerRequest request) {
        Cookie cookie = request.getCookie(COOKIE);
        if (cookie != null) {
            try {
                AppUser user = users.findById(Long.parseLong(cookie.getValue()));
                if (user != null && user.active) {
                    return Optional.of(user);
                }
            } catch (NumberFormatException ignored) {
                // fall through to default user
            }
        }
        return users.findByEmail(defaultEmail);
    }
}
