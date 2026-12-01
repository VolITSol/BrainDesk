package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

@TemplateData
public enum Priority {
    NORMAL,
    HIGH;

    /** Translated label (key priority.NAME). */
    public String getLabel() {
        return I18n.t("priority." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
