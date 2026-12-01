package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

@TemplateData
public enum TicketType {
    INCIDENT("siren", "rose", false),
    SERVICE_REQUEST("shopping-bag", "sky", true),
    CHANGE_REQUEST("sparkles", "violet", true);

    public final String icon;
    /** Tailwind color family used for accents. */
    public final String color;
    public final boolean requiresApproval;

    TicketType(String icon, String color, boolean requiresApproval) {
        this.icon = icon;
        this.color = color;
        this.requiresApproval = requiresApproval;
    }

    public boolean isServiceRequest() {
        return this == SERVICE_REQUEST;
    }

    /** Translated label (key type.NAME). */
    public String getLabel() {
        return I18n.t("type." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
