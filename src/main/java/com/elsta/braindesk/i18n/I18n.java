package com.elsta.braindesk.i18n;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Message lookup for Java code and templates ({@code {i18n:t('key')}}).
 * <p>
 * Bundles: {@code src/main/resources/i18n/messages[_en|_sl|_bs].properties} (UTF-8). Missing keys fall back to
 * German, then to the key itself. Placeholders are {@code {0}}, {@code {1}} … (no MessageFormat quoting rules).
 * Arguments starting with {@code @} are message keys, arguments starting with {@code ~} are German source texts –
 * both are translated as well.
 * <p>
 * Texts coming from the request-form catalog or the database are German source texts; {@link #text(String)}
 * translates them gettext-style via the key {@code f.<slug>}.
 */
public final class I18n {

    private static final Map<Lang, Map<String, String>> BUNDLES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Lang> OVERRIDE = new ThreadLocal<>();

    /** Marker for timeline entries stored as message key + arguments, translated when displayed. */
    public static final String STORED_PREFIX = "⟦i18n⟧";
    private static final String SEP = "\u001F";

    private I18n() {
    }

    // ------------------------------------------------------------------ current language

    public static Lang lang() {
        Lang o = OVERRIDE.get();
        if (o != null) {
            return o;
        }
        ArcContainer c = Arc.container();
        if (c != null && c.requestContext().isActive()) {
            return c.instance(LocaleContext.class).get().lang();
        }
        return Lang.DE;
    }

    /** Runs {@code r} with a fixed language (e.g. to write a message in the requester's language). */
    public static void with(Lang lang, Runnable r) {
        Lang prev = OVERRIDE.get();
        OVERRIDE.set(lang);
        try {
            r.run();
        } finally {
            if (prev == null) {
                OVERRIDE.remove();
            } else {
                OVERRIDE.set(prev);
            }
        }
    }

    // ------------------------------------------------------------------ lookup

    public static String t(String key, Object... args) {
        return tl(lang(), key, args);
    }

    public static String tl(Lang lang, String key, Object... args) {
        String pattern = bundle(lang).get(key);
        if (pattern == null) {
            pattern = bundle(Lang.DE).getOrDefault(key, key);
        }
        return format(lang, pattern, args);
    }

    /** Translates a German source text (form catalog, approval stage labels …); unknown texts stay as they are. */
    public static String text(String german) {
        return textl(lang(), german);
    }

    public static String textl(Lang lang, String german) {
        if (german == null || german.isEmpty() || lang == Lang.DE) {
            return german == null ? "" : german;
        }
        return bundle(lang).getOrDefault("f." + slug(german), german);
    }

    /** All keys with the given prefix in the current language, prefix removed (for the JavaScript dictionary). */
    public static Map<String, String> prefixed(String prefix) {
        Lang l = lang();
        Map<String, String> out = new TreeMap<>();
        bundle(Lang.DE).forEach((k, v) -> {
            if (k.startsWith(prefix)) {
                out.put(k.substring(prefix.length()), bundle(l).getOrDefault(k, v));
            }
        });
        return out;
    }

    // ------------------------------------------------------------------ stored messages (timeline)

    /** Encodes a message so it can be stored and translated later for every reader. */
    public static String stored(String key, Object... args) {
        StringBuilder sb = new StringBuilder(STORED_PREFIX).append(key);
        for (Object a : args) {
            sb.append(SEP).append(a == null ? "" : String.valueOf(a).replace(SEP, " "));
        }
        return sb.toString();
    }

    /** Resolves a text written by {@link #stored}; plain texts (older entries, user comments) are returned unchanged. */
    public static String resolveStored(String body) {
        if (body == null || !body.startsWith(STORED_PREFIX)) {
            return body;
        }
        String[] parts = body.substring(STORED_PREFIX.length()).split(SEP, -1);
        return t(parts[0], (Object[]) Arrays.copyOfRange(parts, 1, parts.length));
    }

    // ------------------------------------------------------------------ helpers

    private static String format(Lang lang, String pattern, Object... args) {
        if (args == null || args.length == 0) {
            return pattern;
        }
        String out = pattern;
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            String s = a == null ? "" : String.valueOf(a);
            if (s.length() > 1 && s.charAt(0) == '@') {
                s = tl(lang, s.substring(1));
            } else if (s.length() > 1 && s.charAt(0) == '~') {
                s = textl(lang, s.substring(1));
            }
            out = out.replace("{" + i + "}", s);
        }
        return out;
    }

    private static Map<String, String> bundle(Lang lang) {
        return BUNDLES.computeIfAbsent(lang, I18n::load);
    }

    private static Map<String, String> load(Lang lang) {
        String path = lang == Lang.DE ? "i18n/messages.properties" : "i18n/messages_" + lang.code + ".properties";
        Properties p = new Properties();
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(path)) {
            if (in != null) {
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load " + path, e);
        }
        Map<String, String> m = new HashMap<>();
        p.forEach((k, v) -> m.put(k.toString(), v.toString()));
        return Map.copyOf(m);
    }

    /** Key slug for German source texts: lower case, umlauts transliterated, everything else becomes '_'. */
    public static String slug(String s) {
        String v = s.toLowerCase(Locale.ROOT)
                .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        v = v.replaceAll("[^a-z0-9]+", "_");
        return v.replaceAll("^_+|_+$", "");
    }
}
