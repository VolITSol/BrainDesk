package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

/** Who may read a knowledge article. Editors and owners of the article's space always can. */
@TemplateData
public enum Visibility {
    /** Everybody at ELSTA. */
    INTERNAL("globe"),
    /** People at the selected locations. */
    LOCATION("map-pin"),
    /** Members of the article's knowledge space. */
    SPACE("users"),
    /** Named people and Entra groups only. */
    CONFIDENTIAL("lock");

    public final String icon;

    Visibility(String icon) {
        this.icon = icon;
    }

    public String getLabel() {
        return I18n.t("visibility." + name());
    }

    public String getHint() {
        return I18n.t("visibility." + name() + ".hint");
    }

    public String getCode() {
        return name();
    }

    public String getIcon() {
        return icon;
    }

    public static Visibility parse(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
