package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Role;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.repository.AppUserRepository;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.PersistenceException;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jboss.logging.Logger;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Maps the user signed in via Microsoft Entra ID (verified ID token) to a BrainDesk user.
 * <ol>
 *   <li>by {@code oid} (object id, stored in {@code app_user.external_id}),</li>
 *   <li>else by {@code preferred_username} (UPN) = e-mail of an existing, not yet linked user → linked now,</li>
 *   <li>else created as a new user (if auto-provisioning is on).</li>
 * </ol>
 * Name and – if enabled – role / Geschäftsführung / Personal are refreshed from the token on every login.
 * Linking uses the UPN rather than the {@code email} claim, because the UPN is controlled by the tenant admins
 * while {@code email} can be set by guests.
 */
@ApplicationScoped
public class EntraUserResolver implements UserResolver {

    private static final Logger LOG = Logger.getLogger(EntraUserResolver.class);

    @Inject
    SecurityIdentity identity;

    @Inject
    AppUserRepository users;

    @Inject
    AuthSettings auth;

    @Override
    public Optional<AppUser> resolve(HttpServerRequest request) {
        if (identity.isAnonymous() || !(identity.getPrincipal() instanceof JsonWebToken jwt)) {
            return Optional.empty();
        }
        Claims c = Claims.of(jwt, identity);
        if (c.oid == null) {
            LOG.warn("Entra-Token ohne oid-Claim – Anmeldung abgelehnt");
            return Optional.empty();
        }

        // Fast path (every request): known, active and nothing to refresh -> no write
        AppUser known = users.find("externalId", c.oid).firstResult();
        if (known != null && known.active && !needsUpdate(known, c)) {
            return Optional.of(known);
        }

        Long id;
        try {
            id = QuarkusTransaction.requiringNew().call(() -> upsert(c));
        } catch (PersistenceException e) {
            // two parallel first requests of the same user -> the other one created it
            LOG.debugf(e, "Entra-Benutzer %s parallel angelegt, lese erneut", c.upn);
            id = QuarkusTransaction.requiringNew().call(() -> upsert(c));
        }
        if (known != null) {
            // the request's session still holds the pre-update copy -> drop it and read the committed state
            users.getEntityManager().detach(known);
        }
        return Optional.ofNullable(users.findById(id));
    }

    private Long upsert(Claims c) {
        AppUser u = users.find("externalId", c.oid).firstResult();
        if (u == null && c.upn != null) {
            u = users.find("lower(email) = ?1 and externalId is null", c.upn.toLowerCase(Locale.ROOT)).firstResult();
            if (u != null) {
                u.externalId = c.oid;
                LOG.infof("Entra-Konto %s mit bestehendem Benutzer #%d verknüpft", c.upn, u.id);
            }
        }
        if (u == null) {
            if (!auth.autoProvision()) {
                throw new AccountException(I18n.t("error.user.notRegistered"));
            }
            u = new AppUser();
            u.externalId = c.oid;
            u.name = c.name != null ? c.name : c.upn;
            u.email = freeEmail(c);
            u.location = auth.defaultLocation();
            u.role = Role.USER;
            u.persistAndFlush();
            LOG.infof("Entra-Benutzer %s angelegt (#%d)", c.upn, u.id);
        }
        if (!u.active) {
            throw new AccountException(I18n.t("error.user.inactive"));
        }
        apply(u, c);
        users.flush(); // unique violations surface here, inside the retry window
        return u.id;
    }

    private boolean needsUpdate(AppUser u, Claims c) {
        if (c.name != null && !c.name.equals(u.name)) {
            return true;
        }
        if (!auth.rolesFromToken()) {
            return false;
        }
        EntraRoles r = c.roles;
        return u.role != r.role() || u.managingDirector != r.managingDirector() || u.hr != r.hr();
    }

    private void apply(AppUser u, Claims c) {
        if (c.name != null) {
            u.name = c.name;
        }
        if (auth.rolesFromToken()) {
            EntraRoles r = c.roles;
            if (u.role != r.role() || u.managingDirector != r.managingDirector() || u.hr != r.hr()) {
                LOG.infof("Rollen von %s aus Entra übernommen: %s%s%s", c.upn, r.role(),
                        r.managingDirector() ? " +GF" : "", r.hr() ? " +HR" : "");
            }
            u.role = r.role();
            u.managingDirector = r.managingDirector();
            u.hr = r.hr();
        }
    }

    /** E-mail column is unique: prefer the mail claim, fall back to the UPN if the mail is taken. */
    private String freeEmail(Claims c) {
        String mail = c.email != null ? c.email : c.upn;
        if (mail != null && users.count("lower(email) = ?1", mail.toLowerCase(Locale.ROOT)) == 0) {
            return mail;
        }
        return Objects.requireNonNullElse(c.upn, c.oid);
    }

    private record Claims(String oid, String upn, String email, String name, EntraRoles roles) {
        static Claims of(JsonWebToken jwt, SecurityIdentity identity) {
            return new Claims(str(jwt, "oid"), str(jwt, "preferred_username"), str(jwt, "email"),
                    str(jwt, "name"), EntraRoles.from(identity.getRoles()));
        }

        private static String str(JsonWebToken jwt, String claim) {
            Object v = jwt.getClaim(claim);
            if (v == null) return null;
            String s = v instanceof jakarta.json.JsonString js ? js.getString() : v.toString();
            return s.isBlank() ? null : s.trim();
        }
    }
}
