package com.elsta.braindesk.security;

import com.elsta.braindesk.entity.ApiToken;
import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.service.WorkflowException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import org.jboss.logging.Logger;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Personal access tokens ("Zugangsschlüssel") for the MCP interface and the API.
 * <ul>
 *   <li>Format {@code bd_} + 40 characters (240 random bits) – recognisable for secret scanners.</li>
 *   <li>Only the SHA-256 hash is stored; the token is shown once after creating it.</li>
 *   <li>Every token expires; the person can revoke it at any time.</li>
 * </ul>
 */
@ApplicationScoped
public class ApiTokens {

    private static final Logger LOG = Logger.getLogger(ApiTokens.class);

    public static final String PREFIX = "bd_";
    /** Allowed lifetimes in days (choice in the form). */
    public static final List<Integer> LIFETIMES = List.of(30, 90, 365);
    public static final int MAX_ACTIVE_PER_USER = 10;

    private static final SecureRandom RANDOM = new SecureRandom();

    /** @param token the clear-text token – shown once, never stored */
    public record Created(ApiToken entity, String token) {
    }

    @Transactional
    public Created create(AppUser user, String name, boolean canWrite, int days, String lang) {
        String label = name == null ? "" : name.trim();
        if (label.isEmpty()) {
            throw new WorkflowException(I18n.t("error.token.nameMissing"));
        }
        if (!LIFETIMES.contains(days)) {
            throw new WorkflowException(I18n.t("error.token.lifetime"));
        }
        if (countActive(user) >= MAX_ACTIVE_PER_USER) {
            throw new WorkflowException(I18n.t("error.token.tooMany", MAX_ACTIVE_PER_USER));
        }
        String token = generate();
        ApiToken t = new ApiToken();
        t.user = user;
        t.name = label.length() > 80 ? label.substring(0, 80) : label;
        t.tokenHash = hash(token);
        t.tokenPrefix = token.substring(0, 10);
        t.canWrite = canWrite;
        t.lang = lang == null ? "de" : lang;
        t.expiresAt = LocalDateTime.now().plusDays(days);
        t.persist();
        LOG.infof("Zugangsschlüssel \"%s\" (#%d, %s) für Benutzer #%d erstellt", t.name, t.id,
                canWrite ? "lesen+schreiben" : "nur lesen", user.id);
        return new Created(t, token);
    }

    public List<ApiToken> listFor(AppUser user) {
        return ApiToken.list("user = ?1 order by revokedAt nulls first, createdAt desc", user);
    }

    @Transactional
    public void revoke(AppUser user, Long tokenId) {
        ApiToken t = tokenId == null ? null : ApiToken.findById(tokenId);
        if (t == null || !t.user.id.equals(user.id)) {
            throw new NotFoundException();
        }
        if (t.revokedAt == null) {
            t.revokedAt = LocalDateTime.now();
            LOG.infof("Zugangsschlüssel #%d von Benutzer #%d widerrufen", t.id, user.id);
        }
    }

    /**
     * Looks up an active token of an active user and notes its use (at most once a minute).
     * Must run inside a transaction.
     */
    public Optional<ApiToken> verify(String token) {
        if (!looksLikeToken(token)) {
            return Optional.empty();
        }
        ApiToken t = ApiToken.find("tokenHash", hash(token)).firstResult();
        if (t == null || !t.isActive() || !t.user.active) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.now();
        if (t.lastUsedAt == null || t.lastUsedAt.isBefore(now.minusMinutes(1))) {
            t.lastUsedAt = now;
        }
        return Optional.of(t);
    }

    long countActive(AppUser user) {
        return ApiToken.count("user = ?1 and revokedAt is null and expiresAt > ?2", user, LocalDateTime.now());
    }

    // ------------------------------------------------------------------ helpers (package-visible for tests)

    static String generate() {
        byte[] bytes = new byte[30];
        RANDOM.nextBytes(bytes);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static boolean looksLikeToken(String token) {
        return token != null && token.length() == PREFIX.length() + 40 && token.startsWith(PREFIX)
                && token.substring(PREFIX.length()).chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '-' || c == '_');
    }

    static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
