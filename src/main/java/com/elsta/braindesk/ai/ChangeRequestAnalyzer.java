package com.elsta.braindesk.ai;

/** Evaluates a change request and decides whether follow-up questions are needed. */
public interface ChangeRequestAnalyzer {

    ChangeRequestAssessment assess(ChangeRequestContext context);

    /** Human readable name, shown in the UI (e.g. "OpenAI gpt-4.1" or "Demo-Modus"). */
    String displayName();
}
