package com.elsta.braindesk.request;

import io.quarkus.qute.TemplateData;

import java.util.List;

/** A titled group of fields, rendered as a card in the request form. */
@TemplateData
public record FormSection(String title, String icon, String hint, List<FormField> fields) {
}
