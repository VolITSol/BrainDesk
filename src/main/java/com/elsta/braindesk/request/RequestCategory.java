package com.elsta.braindesk.request;

import io.quarkus.qute.TemplateData;

import java.util.List;

/** Kind of service request (Anforderungsart) – each one has its own form, see {@link RequestCatalog}. */
@TemplateData
public enum RequestCategory {
    ONBOARDING("Onboarding", "Neue:r Mitarbeiter:in – Zugänge, Hardware & Software", "user-plus", "emerald", true),
    OFFBOARDING("Offboarding", "Austritt – Zugänge sperren, Hardware zurück", "user-minus", "rose", true),
    PERMISSION("Neues Recht", "Berechtigung für ERP, Fileserver, SharePoint …", "key-round", "amber", false),
    HARDWARE("Hardware", "Notebook, Bildschirm, Handy, Headset …", "laptop", "sky", false),
    SOFTWARE("Software / Lizenz", "Programme, M365-Lizenz, VPN, Teams-Telefonie", "app-window", "violet", false),
    HOME_OFFICE("Home-Office", "Fallweise oder Home-Office-Paket", "house", "teal", false),
    OTHER("Sonstiges", "Alles andere – frei beschreiben", "message-square-more", "slate", false);

    public final String label;
    public final String description;
    public final String icon;
    /** Tailwind color family used for accents. */
    public final String color;
    /**
     * HR process: Abteilungsleitung (stage 1) and Geschäftsführung (stage 2) approve;
     * HR is added as watcher automatically.
     */
    public final boolean twoStageApproval;

    RequestCategory(String label, String description, String icon, String color, boolean twoStageApproval) {
        this.label = label;
        this.description = description;
        this.icon = icon;
        this.color = color;
        this.twoStageApproval = twoStageApproval;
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
