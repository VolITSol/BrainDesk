package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.Lang;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Personal access token ("Zugangsschlüssel") with which another AI assistant or an integration acts on behalf
 * of a person via the MCP interface or the API. Only the SHA-256 hash is stored.
 */
@Entity
@Table(name = "api_token")
@TemplateData
public class ApiToken extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    public AppUser user;

    /** Chosen by the person, e.g. "Claude Desktop" or "Copilot Studio". */
    @Column(nullable = false, length = 80)
    public String name;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    public String tokenHash;

    /** First characters of the token, to recognise it in the list. */
    @Column(name = "token_prefix", nullable = false, length = 12)
    public String tokenPrefix;

    /** false = only read (search knowledge, read own tickets); true = also create tickets and comment. */
    @Column(name = "can_write", nullable = false)
    public boolean canWrite;

    /** Language of the texts the assistant gets back (the language the person used when creating it). */
    @Column(nullable = false, length = 5)
    public String lang = "de";

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    public LocalDateTime expiresAt;

    @Column(name = "last_used_at")
    public LocalDateTime lastUsedAt;

    @Column(name = "revoked_at")
    public LocalDateTime revokedAt;

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired() {
        return expiresAt.isBefore(LocalDateTime.now());
    }

    public boolean isActive() {
        return !isRevoked() && !isExpired();
    }

    public Lang getLanguage() {
        Lang l = Lang.parse(lang);
        return l == null ? Lang.DE : l;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
