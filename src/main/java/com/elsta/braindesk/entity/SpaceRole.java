package com.elsta.braindesk.entity;

import com.elsta.braindesk.i18n.I18n;
import io.quarkus.qute.TemplateData;

/**
 * Role of a person or Entra group within one knowledge space.
 * OWNER includes EDITOR includes MEMBER; HANDLER includes MEMBER.
 */
@TemplateData
public enum SpaceRole {
    /** Reads content limited to the space. */
    MEMBER,
    /** Writes and changes content of the space. */
    EDITOR,
    /** Works on requests to the space (used from phase 2). */
    HANDLER,
    /** Approves content, maintains categories and roles of the space. */
    OWNER;

    /** Does holding this role grant {@code other} as well? */
    public boolean includes(SpaceRole other) {
        return this == other || other == MEMBER || (this == OWNER && other == EDITOR);
    }

    public String getLabel() {
        return I18n.t("spaceRole." + name());
    }

    public String getHint() {
        return I18n.t("spaceRole." + name() + ".hint");
    }

    public String getCode() {
        return name();
    }

    public static SpaceRole parse(String s) {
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
