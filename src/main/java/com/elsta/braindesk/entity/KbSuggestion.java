package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Draft of a knowledge article, proposed because IT solved the same problem several times. */
@Entity
@Table(name = "kb_suggestion")
@TemplateData
public class KbSuggestion extends PanacheEntityBase {

    public enum Status { OPEN, PUBLISHED, DISMISSED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Status status = Status.OPEN;

    @Column(nullable = false, length = 200)
    public String title;

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "category_id")
    public KbCategory category;

    @Column(length = 400)
    public String summary;

    @Column(name = "content_markdown", nullable = false, columnDefinition = "text")
    public String contentMarkdown;

    @Column(length = 400)
    public String tags;

    /** Draft written by the LLM (otherwise assembled from the ticket texts). */
    @Column(name = "ai_generated", nullable = false)
    public boolean aiGenerated;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    @Column(name = "decided_at")
    public LocalDateTime decidedAt;

    @ManyToOne
    @JoinColumn(name = "decided_by")
    public AppUser decidedBy;

    @ManyToOne
    @JoinColumn(name = "article_id")
    public KnowledgeArticle article;

    /** The resolved tickets this draft is based on. */
    @ManyToMany
    @JoinTable(name = "kb_suggestion_ticket",
            joinColumns = @JoinColumn(name = "suggestion_id"),
            inverseJoinColumns = @JoinColumn(name = "ticket_id"))
    @OrderBy("createdAt")
    public List<Ticket> tickets = new ArrayList<>();

    public boolean isOpen() {
        return status == Status.OPEN;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
