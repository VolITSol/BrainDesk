package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "ticket")
@TemplateData
public class Ticket extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "ticket_number", nullable = false, unique = true, length = 30)
    public String ticketNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    public TicketType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    public TicketStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Priority priority = Priority.NORMAL;

    @Column(nullable = false, length = 200)
    public String title;

    @Column(nullable = false, columnDefinition = "text")
    public String description;

    @Column(name = "business_justification", columnDefinition = "text")
    public String businessJustification;

    /** Kind of service request (only for SERVICE_REQUEST). */
    @Enumerated(EnumType.STRING)
    @Column(name = "request_category", length = 30)
    public com.elsta.braindesk.request.RequestCategory requestCategory;

    /** Filled-in request form as JSON (see RequestCatalog). */
    @Column(name = "request_data", columnDefinition = "text")
    public String requestData;

    /** Location of the creator at the time of creation. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Location location;

    @ManyToOne(optional = false)
    @JoinColumn(name = "creator_id")
    public AppUser creator;

    @ManyToOne
    @JoinColumn(name = "approver_id")
    public AppUser approver;

    @ManyToOne
    @JoinColumn(name = "assignee_id")
    public AppUser assignee;

    /** Markdown requirement specification produced by the AI agent (Lastenheft). */
    @Column(name = "ai_structured_spec", columnDefinition = "text")
    public String aiStructuredSpec;

    @Column(name = "ai_clarification_round", nullable = false)
    public int aiClarificationRound;

    @Column(name = "rejection_reason", columnDefinition = "text")
    public String rejectionReason;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    public LocalDateTime updatedAt;

    @Column(name = "approved_at")
    public LocalDateTime approvedAt;

    @Column(name = "resolved_at")
    public LocalDateTime resolvedAt;

    /** Optimistic locking – prevents lost updates when approver and IT act at the same time. */
    @Version
    public int version;

    public boolean isChangeRequest() {
        return type == TicketType.CHANGE_REQUEST;
    }

    public boolean isIncident() {
        return type == TicketType.INCIDENT;
    }

    public boolean isServiceRequest() {
        return type == TicketType.SERVICE_REQUEST;
    }

    /** Service request with a structured form (everything except "Sonstiges"). */
    public boolean isHasRequestForm() {
        return requestCategory != null && !requestCategory.isFreeText() && requestData != null;
    }

    public boolean isHighPriority() {
        return priority == Priority.HIGH;
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
