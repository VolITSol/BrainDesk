package com.elsta.braindesk.i18n;

import io.quarkus.qute.TemplateData;

import java.util.Locale;

/** UI languages offered by BrainDesk. German is the source language and the fallback for missing keys. */
@TemplateData
public enum Lang {
    DE("de", "Deutsch", Locale.forLanguageTag("de-AT")),
    EN("en", "English", Locale.forLanguageTag("en-GB")),
    SL("sl", "Slovenščina", Locale.forLanguageTag("sl-SI")),
    BS("bs", "Bosanski", Locale.forLanguageTag("bs-BA"));

    public final String code;
    public final String nativeName;
    public final Locale locale;

    Lang(String code, String nativeName, Locale locale) {
        this.code = code;
        this.nativeName = nativeName;
        this.locale = locale;
    }

    public String getCode() {
        return code;
    }

    /** Accepts "de", "de-AT", "sl_SI", "si" (country code), "hr"/"sr" (understood as Bosnian) … */
    public static Lang parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = v.indexOf('-');
        String primary = dash > 0 ? v.substring(0, dash) : v;
        return switch (primary) {
            case "de" -> DE;
            case "en" -> EN;
            case "sl", "si" -> SL;
            case "bs", "hr", "sr", "sh", "ba" -> BS;
            default -> null;
        };
    }
}
