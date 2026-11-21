package com.elsta.braindesk.request;

import io.quarkus.qute.TemplateData;

import java.util.List;

/** One input of a request form (Anforderungsformular). Built fluently in {@link RequestCatalog}. */
@TemplateData
public class FormField {

    /** APPROVER = selection of a user with role Führungskraft (stored as user id). */
    public enum Kind { TEXT, DATE, TEXTAREA, SELECT, RADIO, CHECKBOXES, CHECKBOX, APPROVER }

    public final String key;
    public final String label;
    public final Kind kind;
    public List<String> options = List.of();
    public boolean required;
    public String placeholder = "";
    public String hint = "";
    /** Full width in the two-column grid. */
    public boolean wide;
    /**
     * Only shown (and validated) if another field has a value: {@code "key"} = checkbox checked,
     * {@code "key=value"} = radio/select/checkbox group contains value.
     */
    public String showIf = "";

    FormField(String key, String label, Kind kind) {
        this.key = key;
        this.label = label;
        this.kind = kind;
        this.wide = kind == Kind.TEXTAREA || kind == Kind.RADIO || kind == Kind.CHECKBOXES;
    }

    FormField req() {
        this.required = true;
        return this;
    }

    FormField ph(String placeholder) {
        this.placeholder = placeholder;
        return this;
    }

    FormField hint(String hint) {
        this.hint = hint;
        return this;
    }

    FormField wide() {
        this.wide = true;
        return this;
    }

    FormField showIf(String condition) {
        this.showIf = condition;
        return this;
    }

    FormField options(List<String> options) {
        this.options = options;
        return this;
    }

    public String getKindName() {
        return kind.name();
    }

    public boolean isMulti() {
        return kind == Kind.CHECKBOXES;
    }
}
