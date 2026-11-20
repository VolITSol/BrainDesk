package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum KbCategory {
    VPN_HOMEOFFICE("VPN & Homeoffice", "laptop"),
    HARDWARE("Hardware & Drucker", "printer"),
    BUSINESS_CENTRAL("Business Central", "chart-column"),
    ELO_DMS("ELO DMS", "folder-archive"),
    MS_TEAMS("MS Teams", "video");

    public final String label;
    public final String icon;

    KbCategory(String label, String icon) {
        this.label = label;
        this.icon = icon;
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
