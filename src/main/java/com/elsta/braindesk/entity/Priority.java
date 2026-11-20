package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum Priority {
    NORMAL("Normal"),
    HIGH("Hoch");

    public final String label;

    Priority(String label) {
        this.label = label;
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
