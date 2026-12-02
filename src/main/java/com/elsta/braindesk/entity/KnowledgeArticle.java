package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDate;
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

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "space_id")
    public KnowledgeSpace space;

    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    @JoinColumn(name = "category_id")
    public KbCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Visibility visibility = Visibility.INTERNAL;

    /** Location names, comma separated (visibility LOCATION). */
    @Column(name = "visible_locations", length = 200)
    public String visibleLocations;

    /** Responsible person who keeps the article current. */
    @ManyToOne
    @JoinColumn(name = "owner_id")
    public AppUser owner;

    /** Date by which the owner should confirm the article is still correct. */
    @Column(name = "review_due")
    public LocalDate reviewDue;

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

    public List<Location> getLocations() {
        return parseLocations(visibleLocations);
    }

    public static List<Location> parseLocations(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).filter(x -> !x.isEmpty())
                .map(x -> {
                    try {
                        return Location.valueOf(x);
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                })
                .filter(java.util.Objects::nonNull).distinct().toList();
    }

    public boolean isReviewOverdue() {
        return reviewDue != null && !reviewDue.isAfter(LocalDate.now());
    }

    public boolean isRestricted() {
        return visibility != Visibility.INTERNAL;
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
