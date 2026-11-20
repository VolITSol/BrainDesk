package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.TicketAttachment;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class TicketAttachmentRepository implements PanacheRepository<TicketAttachment> {

    /** Attachment metadata without loading the binary content. */
    public List<AttachmentInfo> infos(Long ticketId) {
        return getEntityManager().createQuery("""
                        select new com.elsta.braindesk.repository.AttachmentInfo(
                            a.id, a.commentId, a.filename, a.contentType, a.sizeBytes, a.source, a.createdAt)
                        from TicketAttachment a where a.ticket.id = :id order by a.createdAt, a.id
                        """, AttachmentInfo.class)
                .setParameter("id", ticketId)
                .getResultList();
    }

    /** Images (incl. sketches) that can be sent to a vision model, newest first. */
    public List<TicketAttachment> visionImages(Long ticketId, int limit) {
        return find("ticket.id = ?1 and contentType in ?2 order by createdAt desc", ticketId,
                List.of("image/png", "image/jpeg", "image/webp", "image/gif"))
                .page(0, limit).list();
    }
}
