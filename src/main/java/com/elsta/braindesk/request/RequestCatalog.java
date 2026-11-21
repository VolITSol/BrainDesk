package com.elsta.braindesk.request;

import com.elsta.braindesk.entity.Location;
import com.elsta.braindesk.request.FormField.Kind;

import java.util.*;

/**
 * Form definitions per request category. Derived from QWF 202 „MA – Anforderung IT“ and the
 * HR/IT on-/offboarding brainstorming sheet.
 */
public final class RequestCatalog {

    static final String HO_PAKET = "HO-Paket";
    static final String DELETE_WITH_DEADLINE = "Löschen mit Deadline – alles wird zum Termin gelöscht";

    private static final List<String> HARDWARE = List.of("PC", "CAD-PC", "Standardnotebook", "CAD-Notebook",
            "Travel-Notebook", "2. Bildschirm", "Headset", "Handy", "Maus", "Tastatur", "Dockingstation",
            "Notebook-Rucksack", "Notebook-Tasche");
    private static final List<String> SOFTWARE = List.of("Office 365", "ERP", "VPN-Zugang", "SharePoint",
            "Teams-Telefonie", "Mobilfunkvertrag");
    private static final List<String> HO_ITEMS = List.of("2. Dockingstation", "Bildschirm 1", "Bildschirm 2",
            "2. Tastatur", "2. Maus", "2. Bluetooth-Headset");
    private static final List<String> LOCATIONS = Arrays.stream(Location.values()).map(l -> l.label).toList();

    private static final Map<RequestCategory, List<FormSection>> SECTIONS = new EnumMap<>(RequestCategory.class);

    static {
        SECTIONS.put(RequestCategory.ONBOARDING, List.of(
                new FormSection("Mitarbeiter:in", "user-round", "", List.of(
                        text("vorname", "Vorname").req(),
                        text("nachname", "Nachname").req(),
                        date("eintritt", "Eintrittsdatum").req(),
                        text("persNr", "Personalnummer").ph("falls schon bekannt"),
                        text("funktion", "Funktion / Jobtitel").req().ph("z. B. IT-Systemadministrator"),
                        text("abteilung", "Abteilung").req(),
                        approver("abteilungsleiter", "Abteilungsleiter:in").req()
                                .hint("Gibt die Anforderung in Stufe 1 frei – danach die Geschäftsführung."),
                        text("kst", "Kostenstelle"),
                        select("standort", "Standort", LOCATIONS).req(),
                        radio("art", "Art des Dienstverhältnisses", List.of("Angestellte:r", "Arbeiter:in", "Lehrling",
                                "Ferialpraxis", "Studentische:r MA", "Leiharbeiter:in", "Leihangestellte:r", "Extern")).req(),
                        text("arbeitsplatz", "Arbeitsplatz").wide().ph("Ort und Büro, z. B. Kaindorf, Büro IT 1. OG"),
                        check("befristet", "Befristetes Dienstverhältnis").wide(),
                        date("sperrdatum", "Datum der Usersperrung").req().showIf("befristet"),
                        area("hinweisVertrag", "Hinweis zum Dienstverhältnis")
                                .ph("z. B. KST-Wechsel, Arbeiter → Angestellte, Übernahme, Wiedereintritt"))),
                new FormSection("Hardware", "laptop",
                        "Die Hardware wird in der IT abgeholt – inkl. Unterschrift auf der Empfangsbestätigung.", List.of(
                        checks("hardwareNeu", "Neu anschaffen", HARDWARE),
                        check("gebraucht", "Gebrauchte Geräte wären in Ordnung").wide(),
                        checks("hardwareBestand", "Aus dem Bestand übernehmen", HARDWARE))),
                new FormSection("Software & Zugänge", "app-window", "", List.of(
                        checks("software", "Software", SOFTWARE),
                        text("teamsNummer", "Bestehende Teams-Nummer übernehmen").wide()
                                .ph("Nummer und ab wann, z. B. +43 3452 … ab 01.12."))),
                new FormSection("Rollen & Rechte", "key-round",
                        "Rolle angeben oder eine:n Referenzbenutzer:in nennen („Rechte wie Max Mustermann“).", List.of(
                        text("rolleErp", "ERP-Rolle").showIf("software=ERP"),
                        text("rolleFileserver", "Fileserver"),
                        text("lizenzM365", "M365-Lizenz").ph("z. B. E3 oder wie Referenzbenutzer"),
                        text("sharepoint", "SharePoint").showIf("software=SharePoint"),
                        text("mobilfunk", "Mobilfunkpaket").showIf("software=Mobilfunkvertrag"),
                        text("sonstigeSoftware", "Sonstige Software").wide().ph("z. B. CAD, Zeiterfassung …"))),
                new FormSection("Home-Office", "house", "", List.of(
                        radio("homeOffice", "Home-Office",
                                List.of("Kein Home-Office", "Fallweise – keine eigene Hardware nötig", HO_PAKET)),
                        checks("hoPaket", "Inhalt HO-Paket", HO_ITEMS).req().showIf("homeOffice=" + HO_PAKET))),
                new FormSection("E-Mail-Signatur", "signature", "Wird für die Signatur (Lang- und Kurzversion) vorbereitet.", List.of(
                        text("titel", "Akademischer Titel").ph("z. B. Mag., Ing."),
                        text("taetigkeit", "Tätigkeitsbereich"),
                        text("telefon", "Telefon").ph("+43 …"),
                        text("mobil", "Mobil").ph("+43 664 …"))),
                new FormSection("Weiteres", "notebook-pen", "", List.of(
                        area("bemerkung", "Bemerkung").ph("z. B. 2. Teams-Nummer, Sonderwünsche …")))));

        SECTIONS.put(RequestCategory.OFFBOARDING, List.of(
                new FormSection("Mitarbeiter:in", "user-round", "", List.of(
                        text("vorname", "Vorname").req(),
                        text("nachname", "Nachname").req(),
                        date("austritt", "Austrittsdatum").req(),
                        text("persNr", "Personalnummer"),
                        text("abteilung", "Abteilung"),
                        approver("abteilungsleiter", "Abteilungsleiter:in").req()
                                .hint("Gibt die Anforderung in Stufe 1 frei – danach die Geschäftsführung."),
                        select("standort", "Standort", LOCATIONS).req(),
                        text("arbeitsplatz", "Arbeitsplatz").ph("Ort, Büro"),
                        check("remote", "Remote-Mitarbeiter:in"))),
                new FormSection("Umstände des Austritts", "door-open", "Bestimmt, wann und wie der User gesperrt wird.", List.of(
                        radio("umstand", "Umstände", List.of(
                                "Gutes Verhältnis – bleibt bis Ende der Kündigungsfrist",
                                "Schlechtes Verhältnis – sofort dienstfrei, User sofort sperren",
                                "Unterbrechung > 3 Monate (Karenz, Bundesheer, Krankenstand) – deaktivieren, Lizenzen entziehen",
                                "Todesfall – User deaktivieren, DSGVO wird geklärt")).req(),
                        check("uebergabe", "Übergabephase – arbeitet noch eine Zeit mit reduzierten Rechten weiter").wide(),
                        date("uebergabeBis", "Übergabephase bis").req().showIf("uebergabe"))),
                new FormSection("User & Postfach", "mailbox", "", List.of(
                        radio("mailbox", "Was passiert mit User und Mailbox?", List.of(
                                "Stilllegen – User deaktivieren, Mailbox wird Shared Mailbox",
                                DELETE_WITH_DEADLINE,
                                "Sofort löschen – keine Daten bleiben erhalten")).req(),
                        date("loeschDatum", "Löschen am").req().showIf("mailbox=" + DELETE_WITH_DEADLINE),
                        radio("dsgvo", "DSGVO-Einverständnis unterschrieben?", List.of("Ja", "Nein", "Noch offen")).req()
                                .hint("Erlaubt der Firma, Mails und persönliches Laufwerk einzusehen. Ohne Unterschrift wird das "
                                        + "Postfach stillgelegt und eine Abwesenheitsnotiz eingerichtet."),
                        area("abwesenheit", "Abwesenheitsnotiz / Ansprechpartner:in")
                                .ph("z. B. Bitte wenden Sie sich an Maria Muster, maria.muster@elsta.com"),
                        text("zugriff", "Zugriff auf Mailbox / Daten für").wide().ph("Nachfolger:in oder Vorgesetzte:r"))),
                new FormSection("Hardware & Mobilfunk", "package",
                        "Das Equipment ist im Asset-Management hinterlegt – die IT schickt die aktuelle Assetliste. "
                                + "Die Übergabe wird beidseitig unterschrieben.", List.of(
                        radio("rueckgabe", "Rückgabe der Hardware", List.of(
                                "Persönlich in der IT",
                                "Per Paketdienst (versichert)",
                                "Mitarbeiter:in kauft die Hardware heraus")).req(),
                        radio("mobilfunkvertrag", "Mobilfunkvertrag", List.of(
                                "Kündigen", "Rufnummer an Nachfolger:in übergeben", "Kein Firmenvertrag")))),
                new FormSection("Weiteres", "notebook-pen", "", List.of(
                        area("rechte", "Besonderheiten zu Rechten, Lizenzen und Daten")
                                .ph("z. B. Laufwerk H: an Nachfolger:in übergeben, SharePoint-Besitz übertragen …"),
                        area("bemerkung", "Bemerkung")))));

        SECTIONS.put(RequestCategory.PERMISSION, List.of(
                forWhom(),
                new FormSection("Berechtigung", "key-round", "", List.of(
                        select("system", "System", List.of("ERP (Business Central)", "Fileserver / Laufwerk",
                                "SharePoint / Teams", "M365 / Postfach", "VPN", "Sonstiges System")).req(),
                        text("ressource", "Was genau?").req().ph("z. B. Einkauf – Bestellungen anlegen"),
                        radio("zugriff", "Zugriffsart", List.of("Lesen", "Lesen & Schreiben", "Vollzugriff / Admin")).req(),
                        text("referenz", "Referenzbenutzer:in").ph("„Rechte wie …“ (optional)"),
                        date("ab", "Gültig ab"),
                        date("bis", "Befristet bis").hint("leer = unbefristet"))),
                justification()));

        SECTIONS.put(RequestCategory.HARDWARE, List.of(
                new FormSection("Für wen?", "user-round", "", List.of(
                        text("fuerWen", "Mitarbeiter:in").req().ph("Vor- und Nachname"),
                        select("standort", "Standort", LOCATIONS).req())),
                new FormSection("Hardware", "laptop", "Abholung in der IT inkl. Empfangsbestätigung.", List.of(
                        checks("geraete", "Geräte", HARDWARE),
                        text("sonstigeHardware", "Andere Hardware").wide().ph("z. B. Dokumentenkamera, Webcam …"),
                        radio("art", "Art", List.of("Neuanschaffung", "Ersatz – Gerät defekt oder veraltet")).req(),
                        check("gebraucht", "Gebraucht wäre in Ordnung"),
                        date("benoetigtBis", "Benötigt bis"))),
                justification()));

        SECTIONS.put(RequestCategory.SOFTWARE, List.of(
                forWhom(),
                new FormSection("Software", "app-window", "", List.of(
                        checks("software", "Software", SOFTWARE),
                        text("sonstigeSoftware", "Andere Software").wide().ph("Name, Hersteller, ggf. Version"),
                        text("lizenz", "Lizenz / Rolle").ph("oder Referenzbenutzer:in"),
                        date("benoetigtBis", "Benötigt bis"))),
                justification()));

        SECTIONS.put(RequestCategory.HOME_OFFICE, List.of(
                forWhom(),
                new FormSection("Home-Office", "house", "", List.of(
                        radio("variante", "Variante", List.of(
                                "Fallweise – keine gesonderte Hardware, Handy (Firma/privat)", HO_PAKET)).req(),
                        checks("hoPaket", "Inhalt HO-Paket", HO_ITEMS).req().showIf("variante=" + HO_PAKET),
                        date("ab", "Ab"))),
                justification()));

        SECTIONS.put(RequestCategory.OTHER, List.of());
    }

    private RequestCatalog() {
    }

    public static List<FormSection> sections(RequestCategory category) {
        return SECTIONS.getOrDefault(category, List.of());
    }

    public static List<FormField> fields(RequestCategory category) {
        return sections(category).stream().flatMap(s -> s.fields().stream()).toList();
    }

    private static FormSection forWhom() {
        return new FormSection("Für wen?", "user-round", "", List.of(
                text("fuerWen", "Mitarbeiter:in").req().ph("Vor- und Nachname"),
                text("abteilung", "Abteilung")));
    }

    private static FormSection justification() {
        return new FormSection("Begründung", "message-square-text", "Hilft deiner Führungskraft bei der Freigabe.", List.of(
                area("begruendung", "Wofür wird das benötigt?").req()));
    }

    private static FormField text(String key, String label) {
        return new FormField(key, label, Kind.TEXT);
    }

    private static FormField date(String key, String label) {
        return new FormField(key, label, Kind.DATE);
    }

    private static FormField area(String key, String label) {
        return new FormField(key, label, Kind.TEXTAREA);
    }

    private static FormField check(String key, String label) {
        return new FormField(key, label, Kind.CHECKBOX);
    }

    private static FormField select(String key, String label, List<String> options) {
        return new FormField(key, label, Kind.SELECT).options(options);
    }

    private static FormField radio(String key, String label, List<String> options) {
        return new FormField(key, label, Kind.RADIO).options(options);
    }

    private static FormField approver(String key, String label) {
        return new FormField(key, label, Kind.APPROVER);
    }

    private static FormField checks(String key, String label, List<String> options) {
        return new FormField(key, label, Kind.CHECKBOXES).options(options);
    }
}
