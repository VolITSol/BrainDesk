package com.elsta.braindesk.web;

import io.quarkus.qute.TemplateExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formatting helpers usable in all templates, e.g. {@code {ticket.createdAt.ago}}. */
@TemplateExtension
public class TemplateExtensions {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale.GERMAN);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMAN);

    static String fmt(LocalDateTime dt) {
        return dt == null ? "" : DATE_TIME.format(dt);
    }

    static String date(LocalDateTime dt) {
        return dt == null ? "" : DATE.format(dt);
    }

    static String iso(LocalDateTime dt) {
        return dt == null ? "" : dt.toString();
    }

    /** Relative time in German, e.g. "vor 5 Min." */
    static String ago(LocalDateTime dt) {
        if (dt == null) {
            return "";
        }
        Duration d = Duration.between(dt, LocalDateTime.now());
        long minutes = d.toMinutes();
        if (minutes < 1) return "gerade eben";
        if (minutes < 60) return "vor " + minutes + " Min.";
        long hours = d.toHours();
        if (hours < 24) return "vor " + hours + " Std.";
        long days = d.toDays();
        if (days == 1) return "gestern";
        if (days < 7) return "vor " + days + " Tagen";
        return DATE.format(dt);
    }

    /** Truncates long text for previews. */
    static String shorten(String s, int max) {
        if (s == null) return "";
        String v = s.replaceAll("\\s+", " ").trim();
        return v.length() <= max ? v : v.substring(0, max - 1).trim() + "…";
    }
}
