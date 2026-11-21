package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum TicketType {
    INCIDENT("Störung", "siren", "rose", false),
    SERVICE_REQUEST("Bestellung / Berechtigung", "shopping-bag", "sky", true),
    CHANGE_REQUEST("Idee / Change Request", "sparkles", "violet", true);

    public final String label;
    public final String icon;
    /** Tailwind color family used for accents. */
    public final String color;
    public final boolean requiresApproval;

    TicketType(String label, String icon, String color, boolean requiresApproval) {
        this.label = label;
        this.icon = icon;
        this.color = color;
        this.requiresApproval = requiresApproval;
    }

    public boolean isServiceRequest() {
        return this == SERVICE_REQUEST;
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
