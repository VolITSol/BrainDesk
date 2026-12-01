package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.Lang;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MockChangeRequestAnalyzerTest {

    private final MockChangeRequestAnalyzer analyzer = new MockChangeRequestAnalyzer();

    private static ChangeRequestContext ctx(String text, List<ChangeRequestContext.Message> conversation, int round) {
        return new ChangeRequestContext("ELSTA-2026-0099", "Anna", "Kaindorf", "Wareneingang", text,
                conversation, List.of(), round, 3, Lang.DE);
    }

    @Test
    void vagueRequestLeadsToQuestions() {
        ChangeRequestAssessment r = analyzer.assess(ctx("Die Liste nervt.", List.of(), 0));
        assertFalse(r.clear());
        assertFalse(r.questions().isEmpty());
        assertTrue(r.questions().size() <= 3);
    }

    @Test
    void detailedRequestProducesSpec() {
        ChangeRequestAssessment r = analyzer.assess(ctx(
                "Jeden Tag tippe ich ca. 40 Lieferscheinnummern händisch in ELO ein, das dauert 1,5 Stunden. "
                        + "Es wäre super, wenn ELO die Nummer automatisch aus dem Scan erkennt.", List.of(), 0));
        assertTrue(r.clear());
        assertNotNull(r.spec());
        assertTrue(r.spec().affectedSystem().contains("ELO"));
        assertTrue(r.spec().toMarkdown(Lang.DE).contains("### Soll-Zustand"));
    }

    @Test
    void singularTimeUnitCountsAsBenefit() {
        ChangeRequestAssessment r = analyzer.assess(ctx(
                "Im Wareneingang scannen wir Lieferscheine am Kopierer. Das Abtippen der Bestellnummer in ELO dauert "
                        + "täglich 1 Stunde. Es wäre super, wenn ELO die Nummer automatisch erkennt.", List.of(), 0));
        assertTrue(r.clear(), () -> "unexpected questions: " + r.questions());
    }

    @Test
    void lastRoundAlwaysFinishes() {
        ChangeRequestAssessment r = analyzer.assess(ctx("Geht nicht.", List.of(), 2));
        assertTrue(r.clear());
        assertNotNull(r.spec());
    }

    @Test
    void answersAreConsidered() {
        var conversation = List.of(
                new ChangeRequestContext.Message(ChangeRequestContext.Speaker.AI_AGENT, "Welche Liste?"),
                new ChangeRequestContext.Message(ChangeRequestContext.Speaker.REQUESTER,
                        "Die Einkaufsliste in Business Central. Sie lädt jedes Mal 30 Sekunden. "
                                + "Ich würde gerne nur offene Bestellungen sehen, das wäre viel schneller."));
        ChangeRequestAssessment r = analyzer.assess(ctx("Die Liste ist so langsam und unübersichtlich, das nervt.", conversation, 1));
        assertTrue(r.clear());
        assertTrue(r.spec().affectedSystem().contains("Business Central"));
    }
}
