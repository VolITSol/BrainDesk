package com.elsta.braindesk.repository;

import com.elsta.braindesk.entity.AttachmentSource;
import io.quarkus.qute.TemplateData;

import java.time.LocalDateTime;

/** Attachment metadata (without binary content). */
@TemplateData
public record AttachmentInfo(Long id, Long commentId, String filename, String contentType, long sizeBytes,
                             AttachmentSource source, LocalDateTime createdAt) {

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
}
