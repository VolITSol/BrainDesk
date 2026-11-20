package com.elsta.braindesk.service;

import com.elsta.braindesk.entity.*;
import com.elsta.braindesk.repository.TicketAttachmentRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** Validates and stores uploaded files (screenshots, photos of hand sketches, canvas drawings). */
@ApplicationScoped
public class AttachmentService {

    private static final Map<String, String> ALLOWED = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/webp", "webp",
            "image/gif", "gif",
            "application/pdf", "pdf",
            "text/plain", "txt");

    @Inject
    TicketAttachmentRepository attachments;

    @ConfigProperty(name = "braindesk.uploads.max-file-size-bytes", defaultValue = "15728640")
    long maxSize;

    public List<TicketAttachment> storeAll(Ticket ticket, Long commentId, AppUser uploader,
                                           List<FileUpload> uploads, AttachmentSource source) {
        List<TicketAttachment> result = new ArrayList<>();
        if (uploads == null) {
            return result;
        }
        for (FileUpload upload : uploads) {
            if (upload == null || upload.size() == 0 || upload.fileName() == null || upload.fileName().isBlank()) {
                continue;
            }
            try {
                byte[] data = Files.readAllBytes(upload.uploadedFile());
                result.add(store(ticket, commentId, uploader, upload.fileName(), upload.contentType(), data, source));
            } catch (IOException e) {
                throw new WorkflowException("Die Datei „" + upload.fileName() + "“ konnte nicht gelesen werden.");
            }
        }
        return result;
    }

    public TicketAttachment store(Ticket ticket, Long commentId, AppUser uploader, String filename,
                                  String declaredType, byte[] data, AttachmentSource source) {
        if (data.length > maxSize) {
            throw new WorkflowException("Die Datei „%s“ ist zu groß (max. %d MB).".formatted(filename, maxSize / 1024 / 1024));
        }
        String contentType = detectType(data, declaredType);
        if (!ALLOWED.containsKey(contentType)) {
            throw new WorkflowException("Dateityp von „" + filename + "“ wird nicht unterstützt. Erlaubt: Bilder (PNG, JPG, WEBP, GIF), PDF, TXT.");
        }
        TicketAttachment a = new TicketAttachment();
        a.ticket = ticket;
        a.commentId = commentId;
        a.uploadedBy = uploader;
        a.filename = sanitize(filename);
        a.contentType = contentType;
        a.sizeBytes = data.length;
        a.data = data;
        a.source = source;
        a.sha256 = sha256(data);
        attachments.persist(a);
        return a;
    }

    /** Sniffs magic bytes so that the stored content type cannot be spoofed by the client. */
    static String detectType(byte[] d, String declared) {
        if (d.length >= 8 && (d[0] & 0xFF) == 0x89 && d[1] == 'P' && d[2] == 'N' && d[3] == 'G') return "image/png";
        if (d.length >= 3 && (d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 && (d[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (d.length >= 6 && d[0] == 'G' && d[1] == 'I' && d[2] == 'F' && d[3] == '8') return "image/gif";
        if (d.length >= 12 && d[0] == 'R' && d[1] == 'I' && d[2] == 'F' && d[3] == 'F'
                && d[8] == 'W' && d[9] == 'E' && d[10] == 'B' && d[11] == 'P') return "image/webp";
        if (d.length >= 5 && d[0] == '%' && d[1] == 'P' && d[2] == 'D' && d[3] == 'F') return "application/pdf";
        if ("text/plain".equals(declared)) return "text/plain";
        return "application/octet-stream";
    }

    private static String sanitize(String name) {
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = base.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }
}
