package com.elsta.braindesk.web;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.i18n.Lang;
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
    private static final DateTimeFormatter DATE_TIME_EN = DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.UK);
    private static final DateTimeFormatter DATE_EN = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.UK);

    static String fmt(LocalDateTime dt) {
        return dt == null ? "" : (I18n.lang() == Lang.EN ? DATE_TIME_EN : DATE_TIME).format(dt);
    }

    static String date(LocalDateTime dt) {
        return dt == null ? "" : (I18n.lang() == Lang.EN ? DATE_EN : DATE).format(dt);
    }

    static String iso(LocalDateTime dt) {
        return dt == null ? "" : dt.toString();
    }

    /** Relative time, e.g. "vor 5 Min." / "5 min ago". */
    static String ago(LocalDateTime dt) {
        if (dt == null) {
            return "";
        }
        Duration d = Duration.between(dt, LocalDateTime.now());
        long minutes = d.toMinutes();
        if (minutes < 1) return I18n.t("time.justNow");
        if (minutes < 60) return I18n.t("time.minutesAgo", minutes);
        long hours = d.toHours();
        if (hours < 24) return I18n.t("time.hoursAgo", hours);
        long days = d.toDays();
        if (days == 1) return I18n.t("time.yesterday");
        if (days < 7) return I18n.t("time.daysAgo", days);
        return date(dt);
    }

    /** Truncates long text for previews. */
    static String shorten(String s, int max) {
        if (s == null) return "";
        String v = s.replaceAll("\\s+", " ").trim();
        return v.length() <= max ? v : v.substring(0, max - 1).trim() + "…";
    }
}
