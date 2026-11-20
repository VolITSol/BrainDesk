package com.elsta.braindesk.ai;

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

        public String toMarkdown() {
            return """
                    ### Ziel
                    %s

                    ### Ist-Zustand
                    %s

                    ### Soll-Zustand
                    %s

                    ### Betroffenes System
                    %s

                    ### Geschätzter Nutzen
                    %s
                    """.formatted(nz(goal), nz(currentState), nz(targetState), nz(affectedSystem), nz(expectedBenefit)).trim();
        }

        private static String nz(String s) {
            return s == null || s.isBlank() ? "_noch offen_" : s.trim();
        }
    }
}
