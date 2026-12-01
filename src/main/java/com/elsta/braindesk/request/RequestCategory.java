package com.elsta.braindesk.request;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

import java.util.List;

/** Kind of service request (Anforderungsart) – each one has its own form, see {@link RequestCatalog}. */
@TemplateData
public enum RequestCategory {
    ONBOARDING("user-plus", "emerald", true),
    OFFBOARDING("user-minus", "rose", true),
    PERMISSION("key-round", "amber", false),
    HARDWARE("laptop", "sky", false),
    SOFTWARE("app-window", "violet", false),
    HOME_OFFICE("house", "teal", false),
    OTHER("message-square-more", "slate", false);

    public final String icon;
    /** Tailwind color family used for accents. */
    public final String color;
    /**
     * HR process: Abteilungsleitung (stage 1) and Geschäftsführung (stage 2) approve;
     * HR is added as watcher automatically.
     */
    public final boolean twoStageApproval;

    RequestCategory(String icon, String color, boolean twoStageApproval) {
        this.icon = icon;
        this.color = color;
        this.twoStageApproval = twoStageApproval;
    }

    /** Translated label (key reqcat.NAME). */
    public String getLabel() {
        return I18n.t("reqcat." + name());
    }

    public String getDescription() {
        return I18n.t("reqcat." + name() + ".desc");
    }

    public String getCode() {
        return name();
    }

    /** Free-text category: uses the classic title / description / justification fields. */
    public boolean isFreeText() {
        return this == OTHER;
    }

    public List<FormSection> getSections() {
        return RequestCatalog.sections(this);
    }

    public static RequestCategory parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
