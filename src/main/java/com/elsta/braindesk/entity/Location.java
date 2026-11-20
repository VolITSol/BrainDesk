package com.elsta.braindesk.entity;

import io.quarkus.qute.TemplateData;

@TemplateData
public enum Location {
    KAINDORF("Kaindorf", "AT"),
    TUZLA("Tuzla", "BA"),
    DESSAU("Dessau", "DE"),
    LUENEN("Lünen", "DE"),
    TRUMAU("Trumau", "AT");

    public final String label;
    public final String country;

    Location(String label, String country) {
        this.label = label;
        this.country = country;
    }

    /** Constant name, handy for comparisons in templates. */
    public String getCode() {
        return name();
    }
}
