package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum TicketStatus {
    DRAFT_AI_REVIEW("KI-Klärung", "violet", "sparkles"),
    PENDING_APPROVAL("Wartet auf Freigabe", "amber", "hourglass"),
    APPROVED("Freigegeben", "emerald", "badge-check"),
    REJECTED("Abgelehnt", "rose", "circle-x"),
    OPEN("Offen", "sky", "inbox"),
    IN_PROGRESS("In Bearbeitung", "indigo", "wrench"),
    RESOLVED("Gelöst", "slate", "circle-check-big");

    public final String label;
    public final String color;
    public final String icon;

    TicketStatus(String label, String color, String icon) {
        this.label = label;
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

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
