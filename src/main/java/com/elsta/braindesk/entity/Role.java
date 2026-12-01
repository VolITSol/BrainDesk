package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

@TemplateData
public enum Role {
    USER,
    APPROVER,
    IT_AGENT;

    /** Translated label (key role.NAME). */
    public String getLabel() {
        return I18n.t("role." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
