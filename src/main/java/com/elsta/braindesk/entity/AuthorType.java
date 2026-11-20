package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum AuthorType {
    USER, AI_AGENT, APPROVER, IT_AGENT, SYSTEM;

    public static AuthorType of(Role role) {
        return switch (role) {
            case USER -> USER;
            case APPROVER -> APPROVER;
            case IT_AGENT -> IT_AGENT;
        };
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
