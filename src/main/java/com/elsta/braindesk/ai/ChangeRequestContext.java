package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.Lang;
import java.util.List;

/**
 * Snapshot of a change request handed to the AI agent (decoupled from JPA entities, so that the
 * potentially slow LLM call runs outside of a database transaction).
 */
public record ChangeRequestContext(
        String ticketNumber,
        String requesterFirstName,
        String location,
        String department,
        String originalText,
        List<Message> conversation,
        List<Image> images,
        int round,
        int maxRounds,
        Lang lang) {

    public enum Speaker { REQUESTER, AI_AGENT, OTHER }

    public record Message(Speaker speaker, String text) {
    }

    public record Image(String mimeType, String base64, String filename, boolean sketch) {
    }

    public boolean lastRound() {
        return round + 1 >= maxRounds;
    }

    /** Requester messages after the original description. */
    public List<String> requesterAnswers() {
        return conversation.stream().filter(m -> m.speaker() == Speaker.REQUESTER).map(Message::text).toList();
    }
}
