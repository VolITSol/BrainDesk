package com.elsta.braindesk.i18n;

import io.quarkus.arc.Unremovable;
import io.vertx.core.http.Cookie;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

/**
 * Language of the current request: cookie {@value #COOKIE} (set via the language switcher),
 * otherwise the best match from {@code Accept-Language}, otherwise German.
 */
@RequestScoped
@Unremovable // only looked up programmatically via I18n.lang()
public class LocaleContext {

    public static final String COOKIE = "bd_lang";

    @Inject
    HttpServerRequest request;

    private Lang lang;

    public Lang lang() {
        if (lang == null) {
            lang = resolve();
        }
        return lang;
    }

    private Lang resolve() {
        try {
            Cookie c = request.getCookie(COOKIE);
            Lang fromCookie = c == null ? null : Lang.parse(c.getValue());
            if (fromCookie != null) {
                return fromCookie;
            }
            return fromAcceptLanguage(request.getHeader("Accept-Language"));
        } catch (RuntimeException e) {
            // no HTTP request available (e.g. background job)
            return Lang.DE;
        }
    }

    static Lang fromAcceptLanguage(String header) {
        if (header == null || header.isBlank()) {
            return Lang.DE;
        }
        Lang best = null;
        double bestQ = -1;
        for (String part : header.split(",")) {
            String[] p = part.trim().split(";");
            double q = 1.0;
            for (int i = 1; i < p.length; i++) {
                String s = p[i].trim();
                if (s.startsWith("q=")) {
                    try {
                        q = Double.parseDouble(s.substring(2));
                    } catch (NumberFormatException e) {
                        q = 0;
                    }
                }
            }
            Lang l = Lang.parse(p[0]);
            if (l != null && q > bestQ) {
                best = l;
                bestQ = q;
            }
        }
        return best != null ? best : Lang.DE;
    }
}
