package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.i18n.Lang;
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
        SYSTEMS.put("drucker|scanner|kopierer|scan|printer|štampač|printač|tiskalnik", "Drucker / Scanner");
        SYSTEMS.put("\\bvpn\\b|homeoffice", "VPN / Homeoffice");
        SYSTEMS.put("sharepoint|intranet", "SharePoint / Intranet");
        SYSTEMS.put("lager|wareneingang|lieferschein|kommission|warehouse|skladi|delivery note|dobavnic|otpremnic", "Lager- & Logistikprozess");
        SYSTEMS.put("produktion|maschine|schicht|\\bmes\\b|production|proizvodnj|stroj|mašin", "Produktion");
    }

    private static final Pattern PROBLEM = Pattern.compile(
            "dauert|langsam|händisch|manuell|nervt|fehler|umständlich|jedes mal|ständig|immer wieder|"
                    + "unübersichtlich|doppelt|vergessen|kompliziert|abtippen|eintippen|suchen|stört|problem|"
                    + "slow|manual|error|annoying|takes|every time|tedious|"
                    + "sporo|ručno|greška|greške|dugo|svaki put|"
                    + "počasi|ročno|napak|vsakič|traja",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WISH = Pattern.compile(
            "soll|sollte|wäre|würde|wünsch|möchte|automatisch|besser|gerne|super wenn|ideal|perfekt|statt|anstatt|direkt|"
                    + "should|would|want|wish|automatic|instead|"
                    + "trebalo|treba|želi|bilo bi|automatsk|umjesto|"
                    + "moral|želel|bilo bi|avtomatsk|namesto",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BENEFIT = Pattern.compile(
            "(\\d+[\\d.,]*\\s*(min|minute|std|stunde|h\\b|tag|mal|x\\b|%|stück|lieferschein|auftr|bestellung|kolleg|mitarbeit))|"
                    + "täglich|jeden tag|wöchentlich|pro woche|pro tag|daily|every day|weekly|"
                    + "dnevno|svaki dan|sedmično|tjedno|vsak dan|tedensko",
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

        Lang lang = ctx.lang() == null ? Lang.DE : ctx.lang();
        List<String> questions = new ArrayList<>();
        if (systems.isEmpty() && !hasImage) {
            questions.add(I18n.tl(lang, "ai.mock.q.system"));
        }
        if (!hasProblem || all.length() < 60) {
            questions.add(I18n.tl(lang, "ai.mock.q.problem"));
        }
        if (!hasWish) {
            questions.add(I18n.tl(lang, "ai.mock.q.wish"));
        }
        if (questions.size() < 3 && !hasBenefit && !answered) {
            questions.add(I18n.tl(lang, "ai.mock.q.frequency"));
        }

        boolean clear = ctx.lastRound()
                || questions.isEmpty()
                || (answered && questions.size() <= 1 && all.length() >= 100);

        String name = ctx.requesterFirstName();
        if (!clear) {
            List<String> q = questions.stream().limit(3).toList();
            String msg = answered
                    ? I18n.tl(lang, q.size() == 1 ? "ai.mock.followUp.one" : "ai.mock.followUp.many", name)
                    : I18n.tl(lang, q.size() == 1 ? "ai.mock.intro.one" : "ai.mock.intro.many", name, q.size());
            return new ChangeRequestAssessment(false, msg, q, null, null, imageNote(ctx, lang));
        }

        String open = "(" + I18n.tl(lang, "ai.openWithIt") + ")";
        String system = systems.isEmpty() ? open : String.join(", ", systems);
        List<String> sentences = sentences(all);
        String problemText = sentences.stream().filter(s -> PROBLEM.matcher(s).find())
                .collect(Collectors.joining(" "));
        List<String> wishes = sentences.stream().filter(s -> WISH.matcher(s).find()).toList();
        String benefit = findBenefit(all);

        String title = buildTitle(systems, ctx.originalText());
        var spec = new ChangeRequestAssessment.Spec(
                I18n.tl(lang, "ai.mock.goal", systems.isEmpty() ? I18n.tl(lang, "ai.mock.workflow") : systems.get(0),
                        firstSentence(ctx.originalText())),
                problemText.isBlank() ? ctx.originalText().trim() : problemText,
                wishes.isEmpty() ? "- " + open : wishes.stream().map(w -> "- " + w).collect(Collectors.joining("\n")),
                system,
                benefit != null
                        ? I18n.tl(lang, "ai.mock.benefit.stated", benefit)
                        : I18n.tl(lang, "ai.mock.benefit.estimated", ctx.location()));
        String msg = I18n.tl(lang, "ai.mock.done", name);
        return new ChangeRequestAssessment(true, msg, List.of(), title, spec, imageNote(ctx, lang));
    }

    @Override
    public String displayName() {
        return I18n.t("ai.provider.mockRules");
    }

    private static String imageNote(ChangeRequestContext ctx, Lang lang) {
        if (ctx.images().isEmpty()) {
            return null;
        }
        return I18n.tl(lang, "ai.mock.imageNote", ctx.images().size());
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
