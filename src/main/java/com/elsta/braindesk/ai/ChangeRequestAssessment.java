package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.Lang;
import com.elsta.braindesk.i18n.I18n;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Structured result of the AI agent. Produced as JSON by the LLM (or by the mock analyzer).
 *
 * @param clear     true if the requirement is understandable enough for IT
 * @param message   friendly, non-technical message to the requester (German, "du")
 * @param questions 0–3 simple follow-up questions (only if not clear)
 * @param title     short precise title for the ticket
 * @param spec      structured requirement (only if clear)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChangeRequestAssessment(
        boolean clear,
        String message,
        List<String> questions,
        String title,
        Spec spec,
        String imageInsights) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Spec(
            String goal,
            String currentState,
            String targetState,
            String affectedSystem,
            String expectedBenefit) {

        public String toMarkdown(Lang lang) {
            return """
                    ### %s
                    %s

                    ### %s
                    %s

                    ### %s
                    %s

                    ### %s
                    %s

                    ### %s
                    %s
                    """.formatted(
                    I18n.tl(lang, "ai.spec.goal"), nz(lang, goal),
                    I18n.tl(lang, "ai.spec.currentState"), nz(lang, currentState),
                    I18n.tl(lang, "ai.spec.targetState"), nz(lang, targetState),
                    I18n.tl(lang, "ai.spec.affectedSystem"), nz(lang, affectedSystem),
                    I18n.tl(lang, "ai.spec.expectedBenefit"), nz(lang, expectedBenefit)).trim();
        }

        private static String nz(Lang lang, String s) {
            return s == null || s.isBlank() ? "_" + I18n.tl(lang, "ai.spec.open") + "_" : s.trim();
        }
    }
}
