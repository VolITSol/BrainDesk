package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * A timeline entry: user comments, AI questions/specs and status changes (audit trail).
 */
@Entity
@Table(name = "ticket_comment")
@TemplateData
public class TicketComment extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    public Ticket ticket;

    /** Null for AI agent and system entries. */
    @ManyToOne
    @JoinColumn(name = "author_id")
    public AppUser author;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_type", nullable = false, length = 20)
    public AuthorType authorType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public CommentKind kind = CommentKind.COMMENT;

    @Column(nullable = false, columnDefinition = "text")
    public String body;

    /** Internal notes are only visible to IT agents (like Redmine private notes). */
    @Column(nullable = false)
    public boolean internal;

    @Enumerated(EnumType.STRING)
    @Column(name = "old_status", length = 30)
    public TicketStatus oldStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", length = 30)
    public TicketStatus newStatus;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    public boolean isEvent() {
        return kind == CommentKind.STATUS_CHANGE || kind == CommentKind.SYSTEM;
    }

    public boolean isAi() {
        return authorType == AuthorType.AI_AGENT;
    }

    public boolean isAiQuestion() {
        return kind == CommentKind.AI_QUESTION;
    }

    public boolean isAiSpec() {
        return kind == CommentKind.AI_SPEC;
    }

    public String getAuthorName() {
        if (author != null) {
            return author.name;
        }
        return authorType == AuthorType.AI_AGENT ? I18n.t("comment.author.ai") : I18n.t("comment.author.system");
    }

    /** Body in the reader's language: system / status texts are stored as message keys (see {@link I18n#stored}). */
    public String getText() {
        return I18n.resolveStored(body);
    }

    public String getRoleLabel() {
        return switch (authorType) {
            case IT_AGENT -> I18n.t("role.IT_AGENT");
            case APPROVER -> I18n.t("role.APPROVER");
            case AI_AGENT -> I18n.t("comment.role.ai");
            case SYSTEM -> I18n.t("comment.author.system");
            case USER -> "";
        };
    }

    /** Tailwind colour family for the avatar / bubble. */
    public String getTone() {
        return switch (authorType) {
            case IT_AGENT -> "sky";
            case APPROVER -> "amber";
            case AI_AGENT -> "violet";
            case SYSTEM -> "slate";
            case USER -> "emerald";
        };
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
