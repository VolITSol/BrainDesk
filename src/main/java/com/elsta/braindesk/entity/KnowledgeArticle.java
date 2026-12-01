package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

@Entity
@Table(name = "knowledge_article")
@TemplateData
public class KnowledgeArticle extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, length = 200)
    public String title;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    public KbCategory category;

    @Column(length = 400)
    public String summary;

    @Column(name = "content_markdown", nullable = false, columnDefinition = "text")
    public String contentMarkdown;

    /** Comma separated tags. */
    @Column(length = 400)
    public String tags;

    @Column(name = "updated_at", nullable = false)
    public LocalDateTime updatedAt;

    @Column(name = "view_count", nullable = false)
    public int viewCount;

    @Column(name = "helpful_count", nullable = false)
    public int helpfulCount;

    @Column(name = "not_helpful_count", nullable = false)
    public int notHelpfulCount;

    /** Set by {@code ArticleHealthService} when readers keep opening tickets or flag the article. */
    @Column(name = "needs_review", nullable = false)
    public boolean needsReview;

    /** Comma separated reason codes, e.g. "TICKET_AFTER_READ,NOT_HELPFUL". */
    @Column(name = "review_reason", length = 400)
    public String reviewReason;

    /** Last time IT confirmed the article is current (signals before this are ignored). */
    @Column(name = "reviewed_at")
    public LocalDateTime reviewedAt;

    /** Content hash the vector index was built from. */
    @Column(name = "indexed_hash", length = 64)
    public String indexedHash;

    public List<String> getReviewReasons() {
        if (reviewReason == null || reviewReason.isBlank()) {
            return List.of();
        }
        return Arrays.stream(reviewReason.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public List<String> getTagList() {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    @PrePersist
    void onCreate() {
        if (updatedAt == null) {
            updatedAt = LocalDateTime.now();
        }
    }
}
