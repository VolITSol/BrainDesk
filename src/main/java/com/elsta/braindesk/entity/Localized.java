package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;

/** Picks the text for the current UI language from per-language columns; German is the fallback. */
final class Localized {

    private Localized() {
    }

    static String pick(String de, String en, String sl, String bs) {
        String v = switch (I18n.lang()) {
            case EN -> en;
            case SL -> sl;
            case BS -> bs;
            case DE -> de;
        };
        return v == null || v.isBlank() ? de : v;
    }
}
