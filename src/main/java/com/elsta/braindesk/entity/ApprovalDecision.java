package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

/** State of one stage in a ticket's approval chain. */
@TemplateData
public enum ApprovalDecision {
    WAITING("slate", "clock"),
    PENDING("amber", "hourglass"),
    APPROVED("emerald", "check"),
    REJECTED("rose", "x"),
    CANCELLED("slate", "minus");

    public final String color;
    public final String icon;

    ApprovalDecision(String color, String icon) {
        this.color = color;
        this.icon = icon;
    }

    /** Translated label (key decision.NAME). */
    public String getLabel() {
        return I18n.t("decision." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
