package com.elsta.braindesk.request;

import com.elsta.braindesk.entity.AppUser;
import com.elsta.braindesk.entity.Role;
import com.elsta.braindesk.repository.AppUserRepository;
import com.elsta.braindesk.request.FormField.Kind;
import com.elsta.braindesk.service.WorkflowException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.qute.TemplateData;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/** Validates submitted request forms and turns them into ticket title / description / display data. */
@ApplicationScoped
public class RequestFormService {

    private static final int MAX_VALUE = 2000;
    private static final DateTimeFormatter DE_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    @Inject
    ObjectMapper mapper;

    @Inject
    AppUserRepository users;

    /** Validated form content, ready to be stored on the ticket. */
    /** @param departmentHead user chosen as Abteilungsleitung (on-/offboarding), otherwise null */
    public record Submission(RequestCategory category, String json, String title, String description,
                             String justification, AppUser departmentHead) {
    }

    @TemplateData
    public record Entry(String label, String value, boolean wide) {
    }

    @TemplateData
    public record Section(String title, String icon, List<Entry> entries) {
    }

    /**
     * Validates the JSON sent by the browser against the catalog.
     *
     * @throws WorkflowException with a user friendly message if something is missing
     */
    public Submission validate(RequestCategory category, String rawJson) {
        Map<String, Object> input = parse(rawJson);
        Map<String, Object> clean = new LinkedHashMap<>();
        for (FormField f : RequestCatalog.fields(category)) {
            Object value = normalize(f, input.get(f.key));
            if (value != null && f.kind == Kind.APPROVER) {
                AppUser u = users.findById((Long) value);
                if (u == null || !u.active || u.role != Role.APPROVER) {
                    throw new WorkflowException("Bitte wähle bei „" + f.label + "“ eine Führungskraft aus der Liste.");
                }
            }
            if (value != null) {
                clean.put(f.key, value);
            }
        }
        // drop fields whose condition is not met, then check required ones
        for (FormField f : RequestCatalog.fields(category)) {
            if (!visible(f, clean)) {
                clean.remove(f.key);
            } else if (f.required && !clean.containsKey(f.key)) {
                throw new WorkflowException(f.kind == Kind.CHECKBOXES
                        ? "Bitte wähle bei „" + f.label + "“ mindestens einen Eintrag aus."
                        : "Bitte fülle das Feld „" + f.label + "“ aus.");
            }
        }
        checkAtLeastOne(category, clean);

        String json;
        try {
            json = mapper.writeValueAsString(clean);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        AppUser departmentHead = clean.get("abteilungsleiter") instanceof Long id ? users.findById(id) : null;
        return new Submission(category, json, title(category, clean), description(category, clean),
                justification(category, clean), departmentHead);
    }

    /** Sections with filled-in values for the ticket detail page. */
    public List<Section> render(RequestCategory category, String json) {
        if (category == null || json == null || json.isBlank()) {
            return List.of();
        }
        Map<String, Object> data = parse(json);
        List<Section> result = new ArrayList<>();
        for (FormSection s : RequestCatalog.sections(category)) {
            List<Entry> entries = new ArrayList<>();
            for (FormField f : s.fields()) {
                String v = display(f, data.get(f.key));
                if (!v.isEmpty()) {
                    entries.add(new Entry(f.label, v, f.wide || f.kind == Kind.CHECKBOX));
                }
            }
            if (!entries.isEmpty()) {
                result.add(new Section(s.title(), s.icon(), entries));
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> parse(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (JsonProcessingException e) {
            throw new WorkflowException("Das Formular konnte nicht gelesen werden – bitte lade die Seite neu.");
        }
    }

    private static Object normalize(FormField f, Object raw) {
        if (raw == null) {
            return null;
        }
        switch (f.kind) {
            case CHECKBOX:
                return Boolean.TRUE.equals(raw) || "true".equals(raw) || "Ja".equals(raw) || "on".equals(raw) ? "Ja" : null;
            case CHECKBOXES: {
                Collection<?> list = raw instanceof Collection<?> c ? c : List.of(raw);
                List<String> picked = f.options.stream().filter(o -> list.contains(o)).toList();
                return picked.isEmpty() ? null : picked;
            }
            case APPROVER: {
                Long id = toLong(raw);
                return id;
            }
            case RADIO:
            case SELECT:
                return f.options.contains(String.valueOf(raw)) ? String.valueOf(raw) : null;
            case DATE: {
                String s = String.valueOf(raw).trim();
                try {
                    return s.isEmpty() ? null : LocalDate.parse(s).toString();
                } catch (DateTimeParseException e) {
                    throw new WorkflowException("„" + f.label + "“ ist kein gültiges Datum.");
                }
            }
            default: {
                String s = String.valueOf(raw).trim();
                if (s.isEmpty()) {
                    return null;
                }
                return s.length() > MAX_VALUE ? s.substring(0, MAX_VALUE) : s;
            }
        }
    }

    static boolean visible(FormField f, Map<String, Object> data) {
        if (f.showIf == null || f.showIf.isEmpty()) {
            return true;
        }
        int eq = f.showIf.indexOf('=');
        if (eq < 0) {
            return data.containsKey(f.showIf);
        }
        Object v = data.get(f.showIf.substring(0, eq));
        String expected = f.showIf.substring(eq + 1);
        return v instanceof Collection<?> c ? c.contains(expected) : expected.equals(v);
    }

    private static void checkAtLeastOne(RequestCategory category, Map<String, Object> d) {
        switch (category) {
            case HARDWARE -> {
                if (!d.containsKey("geraete") && !d.containsKey("sonstigeHardware")) {
                    throw new WorkflowException("Bitte wähle mindestens ein Gerät aus oder beschreibe die Hardware.");
                }
            }
            case SOFTWARE -> {
                if (!d.containsKey("software") && !d.containsKey("sonstigeSoftware")) {
                    throw new WorkflowException("Bitte wähle eine Software aus oder trage sie unter „Andere Software“ ein.");
                }
            }
            default -> { }
        }
    }

    private static String title(RequestCategory c, Map<String, Object> d) {
        String person = join(s(d, "vorname"), s(d, "nachname"));
        return switch (c) {
            case ONBOARDING -> "Onboarding: " + person + " – Eintritt " + deDate(s(d, "eintritt"));
            case OFFBOARDING -> "Offboarding: " + person + " – Austritt " + deDate(s(d, "austritt"));
            case PERMISSION -> "Neues Recht: " + s(d, "system") + " – " + s(d, "fuerWen");
            case HARDWARE -> "Hardware: " + list(d, "geraete", "sonstigeHardware") + " – " + s(d, "fuerWen");
            case SOFTWARE -> "Software: " + list(d, "software", "sonstigeSoftware") + " – " + s(d, "fuerWen");
            case HOME_OFFICE -> "Home-Office: " + s(d, "variante").split(" – ")[0] + " – " + s(d, "fuerWen");
            case OTHER -> c.label;
        };
    }

    private static String justification(RequestCategory c, Map<String, Object> d) {
        if (d.containsKey("begruendung")) {
            return s(d, "begruendung");
        }
        return switch (c) {
            case ONBOARDING -> "Neue:r Mitarbeiter:in ab " + deDate(s(d, "eintritt")) + " – "
                    + s(d, "funktion") + ", " + s(d, "abteilung");
            case OFFBOARDING -> "Austritt am " + deDate(s(d, "austritt")) + " – " + s(d, "umstand");
            default -> null;
        };
    }

    /** Plain text version (used for previews, search and as a fallback). */
    private String description(RequestCategory c, Map<String, Object> d) {
        StringBuilder sb = new StringBuilder();
        for (FormSection s : RequestCatalog.sections(c)) {
            StringBuilder part = new StringBuilder();
            for (FormField f : s.fields()) {
                String v = display(f, d.get(f.key));
                if (!v.isEmpty()) {
                    part.append(f.label).append(": ").append(v).append('\n');
                }
            }
            if (!part.isEmpty()) {
                sb.append(s.title()).append('\n').append(part).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private String display(FormField f, Object v) {
        if (v == null) {
            return "";
        }
        if (f.kind == Kind.APPROVER) {
            Long id = toLong(v);
            AppUser u = id == null ? null : users.findById(id);
            return u == null ? "" : u.name;
        }
        if (v instanceof Collection<?> c) {
            return c.stream().map(String::valueOf).collect(Collectors.joining(", "));
        }
        String s = String.valueOf(v);
        return f.kind == Kind.DATE ? deDate(s) : s;
    }

    private static Long toLong(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            String s = String.valueOf(v).trim();
            return s.isEmpty() ? null : Long.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String deDate(String iso) {
        try {
            return iso.isEmpty() ? "" : DE_DATE.format(LocalDate.parse(iso));
        } catch (DateTimeParseException e) {
            return iso;
        }
    }

    private static String s(Map<String, Object> d, String key) {
        Object v = d.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    private static String list(Map<String, Object> d, String listKey, String extraKey) {
        List<String> parts = new ArrayList<>();
        if (d.get(listKey) instanceof Collection<?> c) {
            c.forEach(o -> parts.add(String.valueOf(o)));
        }
        if (d.containsKey(extraKey)) {
            parts.add(s(d, extraKey));
        }
        return String.join(", ", parts);
    }

    private static String join(String a, String b) {
        return (a + " " + b).trim();
    }
}
