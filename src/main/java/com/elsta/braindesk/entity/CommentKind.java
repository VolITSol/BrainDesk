package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

/** Kind of timeline entry (inspired by Redmine journals: notes vs. attribute changes). */
@TemplateData
public enum CommentKind {
    COMMENT, AI_QUESTION, AI_SPEC, STATUS_CHANGE, SYSTEM;

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
