package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.Location;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Named;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Which login is active: Mock-Auth (demo user switcher) or Microsoft Entra ID.
 * Accessible in templates via {@code {inject:authSettings...}}.
 */
@Named("authSettings")
@ApplicationScoped
public class AuthSettings {

    private static final Logger LOG = Logger.getLogger(AuthSettings.class);
    private static final String NOT_CONFIGURED = "not-configured";

    @ConfigProperty(name = "braindesk.auth.entra.enabled", defaultValue = "false")
    boolean entraEnabled;

    @ConfigProperty(name = "braindesk.auth.entra.roles-from-token", defaultValue = "true")
    boolean rolesFromToken;

    @ConfigProperty(name = "braindesk.auth.entra.auto-provision", defaultValue = "true")
    boolean autoProvision;

    @ConfigProperty(name = "braindesk.auth.entra.default-location", defaultValue = "KAINDORF")
    String defaultLocation;

    @ConfigProperty(name = "quarkus.oidc.auth-server-url", defaultValue = NOT_CONFIGURED)
    String authServerUrl;

    @ConfigProperty(name = "quarkus.oidc.client-id", defaultValue = NOT_CONFIGURED)
    String clientId;

    @ConfigProperty(name = "quarkus.oidc.credentials.secret", defaultValue = NOT_CONFIGURED)
    String clientSecret;

    /** Fail fast with a readable message instead of an obscure OIDC error at the first request. */
    void onStart(@Observes StartupEvent ev) {
        if (!entraEnabled) {
            LOG.warn("Anmeldung: Mock-Auth (Benutzer-Umschalter) – nur für Demo/Entwicklung geeignet");
            return;
        }
        StringBuilder missing = new StringBuilder();
        if (authServerUrl.contains(NOT_CONFIGURED)) missing.append(" ENTRA_TENANT_ID");
        if (NOT_CONFIGURED.equals(clientId)) missing.append(" ENTRA_CLIENT_ID");
        if (NOT_CONFIGURED.equals(clientSecret)) missing.append(" ENTRA_CLIENT_SECRET");
        if (!missing.isEmpty()) {
            throw new IllegalStateException("BRAINDESK_ENTRA_ENABLED=true, aber es fehlt:" + missing);
        }
        defaultLocation();
        LOG.infof("Anmeldung: Microsoft Entra ID (Rollen aus Token: %s, automatisch anlegen: %s)",
                rolesFromToken, autoProvision);
    }

    public boolean isEntra() {
        return entraEnabled;
    }

    /** Demo user switcher is only offered without real login. */
    public boolean isMock() {
        return !entraEnabled;
    }

    public boolean rolesFromToken() {
        return rolesFromToken;
    }

    public boolean autoProvision() {
        return autoProvision;
    }

    public Location defaultLocation() {
        try {
            return Location.valueOf(defaultLocation.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("BRAINDESK_DEFAULT_LOCATION unbekannt: " + defaultLocation);
        }
    }
}
