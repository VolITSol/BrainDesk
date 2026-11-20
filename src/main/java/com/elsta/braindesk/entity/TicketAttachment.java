package com.elsta.braindesk.entity;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import io.quarkus.qute.TemplateData;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "ticket_attachment")
@TemplateData(ignore = "data")
public class TicketAttachment extends PanacheEntityBase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    public Ticket ticket;

    @Column(name = "comment_id")
    public Long commentId;

    @ManyToOne
    @JoinColumn(name = "uploaded_by")
    public AppUser uploadedBy;

    @Column(nullable = false, length = 255)
    public String filename;

    @Column(name = "content_type", nullable = false, length = 120)
    public String contentType;

    @Column(name = "size_bytes", nullable = false)
    public long sizeBytes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public AttachmentSource source = AttachmentSource.UPLOAD;

    @Column(nullable = false, columnDefinition = "bytea")
    public byte[] data;

    @Column(length = 64)
    public String sha256;

    @Column(name = "created_at", nullable = false)
    public LocalDateTime createdAt;

    public boolean isImage() {
        return contentType != null && contentType.startsWith("image/");
    }

    public boolean isSketch() {
        return source == AttachmentSource.SKETCH;
    }

    public String getSizeLabel() {
        if (sizeBytes < 1024) return sizeBytes + " B";
        if (sizeBytes < 1024 * 1024) return (sizeBytes / 1024) + " KB";
        return String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0));
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
