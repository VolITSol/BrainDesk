package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** One stage of a ticket's approval chain, e.g. 1 = Abteilungsleitung, 2 = Geschäftsführung. */
@Entity
@Table(name = "ticket_approval")
@TemplateData
public class TicketApproval extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "ticket_id")
    public Ticket ticket;

    @Column(nullable = false)
    public int stage;

    /** Role of the approver in this stage, e.g. "Abteilungsleitung". */
    @Column(nullable = false, length = 60)
    public String label;

    @ManyToOne(optional = false)
    @JoinColumn(name = "approver_id")
    public AppUser approver;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public ApprovalDecision decision;

    @Column(name = "decided_at")
    public LocalDateTime decidedAt;

    @Column(columnDefinition = "text")
    public String note;

    /** Stage label in the reader's language (stored in German, e.g. "Abteilungsleitung"). */
    public String getLabelText() {
        return com.elsta.braindesk.i18n.I18n.text(label);
    }
}
