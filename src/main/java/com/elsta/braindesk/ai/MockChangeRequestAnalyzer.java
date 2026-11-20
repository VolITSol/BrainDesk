package com.elsta.braindesk.ai;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Rule based stand-in for the LLM so that BrainDesk works out-of-the-box without an API key.
 * It mimics the agent behaviour: asks simple questions when system / problem / wish are missing
 * and builds a structured specification once enough information is available.
 */
@ApplicationScoped
public class MockChangeRequestAnalyzer implements ChangeRequestAnalyzer {

    private static final Map<String, String> SYSTEMS = new LinkedHashMap<>();

    static {
        SYSTEMS.put("business central|\\bbc\\b|navision|dynamics|\\berp\\b", "Business Central");
        SYSTEMS.put("\\belo\\b|\\bdms\\b|archiv", "ELO DMS");
        SYSTEMS.put("teams", "MS Teams");
        SYSTEMS.put("excel|tabelle", "Excel");
        SYSTEMS.put("outlook|e-mail|email|\\bmail", "Outlook / E-Mail");
        SYSTEMS.put("drucker|scanner|kopierer|scan", "Drucker / Scanner");
        SYSTEMS.put("\\bvpn\\b|homeoffice", "VPN / Homeoffice");
        SYSTEMS.put("sharepoint|intranet", "SharePoint / Intranet");
        SYSTEMS.put("lager|wareneingang|lieferschein|kommission", "Lager- & Logistikprozess");
        SYSTEMS.put("produktion|maschine|schicht|\\bmes\\b", "Produktion");
    }

    private static final Pattern PROBLEM = Pattern.compile(
            "dauert|langsam|händisch|manuell|nervt|fehler|umständlich|jedes mal|ständig|immer wieder|"
                    + "unübersichtlich|doppelt|vergessen|kompliziert|abtippen|eintippen|suchen|stört|problem",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WISH = Pattern.compile(
            "soll|sollte|wäre|würde|wünsch|möchte|automatisch|besser|gerne|super wenn|ideal|perfekt|statt|anstatt|direkt",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BENEFIT = Pattern.compile(
            "(\\d+[\\d.,]*\\s*(min|minute|std|stunde|h\\b|tag|mal|x\\b|%|stück|lieferschein|auftr|bestellung|kolleg|mitarbeit))|"
                    + "täglich|jeden tag|wöchentlich|pro woche|pro tag",
            Pattern.CASE_INSENSITIVE);

    @Override
    public ChangeRequestAssessment assess(ChangeRequestContext ctx) {
        String all = (ctx.originalText() + " " + String.join(" ", ctx.requesterAnswers())).trim();
        List<String> systems = detectSystems(all);
        boolean hasProblem = PROBLEM.matcher(all).find();
        boolean hasWish = WISH.matcher(all).find();
        boolean hasBenefit = BENEFIT.matcher(all).find();
        boolean hasImage = !ctx.images().isEmpty();
        boolean answered = !ctx.requesterAnswers().isEmpty();

        List<String> questions = new ArrayList<>();
        if (systems.isEmpty() && !hasImage) {
            questions.add("In welchem Programm oder bei welchem Ablauf passiert das – z. B. Business Central, ELO, Excel, Teams oder am Drucker?");
        }
        if (!hasProblem || all.length() < 60) {
            questions.add("Was genau stört dich heute daran – dauert es zu lange, passieren Fehler oder fehlt dir etwas?");
        }
        if (!hasWish) {
            questions.add("Wie sähe für dich die perfekte Lösung aus? Ein Satz reicht völlig.");
        }
        if (questions.size() < 3 && !hasBenefit && !answered) {
            questions.add("Wie oft kommt das ungefähr vor (z. B. täglich oder wöchentlich) und wie viele Kolleg:innen betrifft es?");
        }

        boolean clear = ctx.lastRound()
                || questions.isEmpty()
                || (answered && questions.size() <= 1 && all.length() >= 100);

        String name = ctx.requesterFirstName();
        if (!clear) {
            List<String> q = questions.stream().limit(3).toList();
            String msg = answered
                    ? "Danke dir, " + name + "! Fast geschafft – nur noch " + (q.size() == 1 ? "eine Kleinigkeit:" : "kurz zu diesen Punkten:")
                    : "Danke für deine Idee, " + name + "! Damit die IT genau versteht, was du brauchst, habe ich noch "
                    + (q.size() == 1 ? "eine kurze Frage:" : q.size() + " kurze Fragen:");
            return new ChangeRequestAssessment(false, msg, q, null, null, imageNote(ctx));
        }

        String system = systems.isEmpty() ? "(offen – mit IT klären)" : String.join(", ", systems);
        List<String> sentences = sentences(all);
        String problemText = sentences.stream().filter(s -> PROBLEM.matcher(s).find())
                .collect(Collectors.joining(" "));
        List<String> wishes = sentences.stream().filter(s -> WISH.matcher(s).find()).toList();
        String benefit = findBenefit(all);

        String title = buildTitle(systems, ctx.originalText());
        var spec = new ChangeRequestAssessment.Spec(
                "Verbesserung im Bereich " + (systems.isEmpty() ? "Arbeitsablauf" : systems.get(0))
                        + ": " + firstSentence(ctx.originalText()),
                problemText.isBlank() ? ctx.originalText().trim() : problemText,
                wishes.isEmpty() ? "- (offen – mit IT klären)" : wishes.stream().map(w -> "- " + w).collect(Collectors.joining("\n")),
                system,
                benefit != null
                        ? benefit + " (Angabe der anfragenden Person)"
                        : "Zeitersparnis und weniger Fehler im Tagesgeschäft am Standort " + ctx.location()
                        + " (grobe Schätzung – mit Fachbereich verifizieren)");
        String msg = "Super, " + name + ", jetzt ist alles klar! Ich habe daraus eine strukturierte Anforderung "
                + "(Lastenheft) erstellt und sie zur Freigabe weitergeleitet.";
        return new ChangeRequestAssessment(true, msg, List.of(), title, spec, imageNote(ctx));
    }

    @Override
    public String displayName() {
        return "Demo-Modus (regelbasiert)";
    }

    private static String imageNote(ChangeRequestContext ctx) {
        if (ctx.images().isEmpty()) {
            return null;
        }
        return ctx.images().size() + " Bild(er) angehängt (Skizze/Screenshot). Im Demo-Modus erfolgt keine "
                + "automatische Bildanalyse – mit API-Key wertet das Vision-Modell die Skizze aus.";
    }

    private static List<String> detectSystems(String text) {
        String lower = text.toLowerCase(Locale.GERMAN);
        List<String> found = new ArrayList<>();
        SYSTEMS.forEach((regex, label) -> {
            if (Pattern.compile(regex).matcher(lower).find()) {
                found.add(label);
            }
        });
        return found;
    }

    private static List<String> sentences(String text) {
        return Arrays.stream(text.split("(?<=[.!?])\\s+|\\R+"))
                .map(String::trim).filter(s -> s.length() > 3).distinct().toList();
    }

    private static String firstSentence(String text) {
        String s = sentences(text).stream().findFirst().orElse(text).trim();
        return s.length() > 160 ? s.substring(0, 157) + "…" : s;
    }

    private static String findBenefit(String text) {
        for (String s : sentences(text)) {
            Matcher m = BENEFIT.matcher(s);
            if (m.find()) {
                return s;
            }
        }
        return null;
    }

    private static String buildTitle(List<String> systems, String original) {
        String base = firstSentence(original).replaceAll("[.!?]+$", "");
        if (base.length() > 60) {
            base = base.substring(0, 59).trim() + "…";
        }
        return systems.isEmpty() ? base : systems.get(0) + ": " + base;
    }
}
