package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

/** State of one stage in a ticket's approval chain. */
@TemplateData
public enum ApprovalDecision {
    WAITING("Folgt", "slate", "clock"),
    PENDING("Offen", "amber", "hourglass"),
    APPROVED("Freigegeben", "emerald", "check"),
    REJECTED("Abgelehnt", "rose", "x"),
    CANCELLED("Entfällt", "slate", "minus");

    public final String label;
    public final String color;
    public final String icon;

    ApprovalDecision(String label, String color, String icon) {
        this.label = label;
        this.color = color;
        this.icon = icon;
    }

    public String getCode() {
        return name();
    }
}
