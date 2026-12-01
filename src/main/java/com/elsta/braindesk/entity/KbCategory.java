package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

@TemplateData
public enum KbCategory {
    VPN_HOMEOFFICE("laptop"),
    HARDWARE("printer"),
    BUSINESS_CENTRAL("chart-column"),
    ELO_DMS("folder-archive"),
    MS_TEAMS("video");

    public final String icon;

    KbCategory(String icon) {
        this.icon = icon;
    }

    /** Translated label (key kbcat.NAME). */
    public String getLabel() {
        return I18n.t("kbcat." + name());
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
