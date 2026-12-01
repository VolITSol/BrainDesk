package com.elsta.braindesk.i18n;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateExtension;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Template access: {@code {i18n:t('nav.home')}}, {@code {i18n:t('tickets.count', n)}},
 * {@code {i18n:text(field.label)}}, {@code {i18n:lang.code}}, {@code {i18n:langs}}, {@code {i18n:js}}.
 */
@TemplateExtension(namespace = "i18n")
public class I18nExtensions {

    static String t(String key, Object... args) {
        return I18n.t(key, args);
    }

    /** Translates a German source text (gettext style). */
    static String text(String german) {
        return I18n.text(german);
    }

    /** Translates a stored timeline text (key + args) or returns it unchanged. */
    static String stored(String body) {
        return I18n.resolveStored(body);
    }

    static Lang lang() {
        return I18n.lang();
    }

    static List<Lang> langs() {
        return List.of(Lang.values());
    }

    /** JSON dictionary of all {@code js.*} keys for app.js (rendered into the page as window.I18N). */
    static RawString js() {
        Map<String, String> m = I18n.prefixed("js.");
        String json = m.entrySet().stream()
                .map(e -> quote(e.getKey()) + ":" + quote(e.getValue()))
                .collect(Collectors.joining(",", "{", "}"));
        return new RawString(json);
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '<' -> sb.append("\\u003c");
                case '>' -> sb.append("\\u003e");
                case '&' -> sb.append("\\u0026");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }
}
