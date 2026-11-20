package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum Role {
    USER("Mitarbeiter:in"),
    APPROVER("Führungskraft"),
    IT_AGENT("IT-Support");

    public final String label;

    Role(String label) {
        this.label = label;
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
