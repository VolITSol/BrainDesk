package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

@TemplateData
public enum TicketStatus {
    DRAFT_AI_REVIEW("violet", "sparkles"),
    PENDING_APPROVAL("amber", "hourglass"),
    APPROVED("emerald", "badge-check"),
    REJECTED("rose", "circle-x"),
    OPEN("sky", "inbox"),
    IN_PROGRESS("indigo", "wrench"),
    RESOLVED("slate", "circle-check-big");

    public final String color;
    public final String icon;

    TicketStatus(String color, String icon) {
        this.color = color;
        this.icon = icon;
    }

    public boolean isClosed() {
        return this == RESOLVED || this == REJECTED;
    }

    /** Statuses in which IT is expected to act. */
    public boolean isItQueue() {
        return this == OPEN || this == APPROVED || this == IN_PROGRESS;
    }

    /** Translated label (key status.NAME). */
    public String getLabel() {
        return I18n.t("status." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
