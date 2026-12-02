package com.elsta.braindesk.knowledge;

import com.elsta.braindesk.ai.LlmText;
import com.elsta.braindesk.entity.Visibility;
import com.elsta.braindesk.i18n.I18n;
import com.elsta.braindesk.security.VisibilityFilter;
import com.elsta.braindesk.service.MarkdownRenderer;
import io.quarkus.qute.TemplateData;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Antworten statt Trefferlisten": answers a search question from the best matching article sections.
 * With an LLM the answer is written in the reader's language with numbered source references;
 * without one the best section is shown as an extract (always with sources).
 * <p>
 * Only sections the person may read are considered. Sections of confidential articles are never sent to the
 * external AI service; if nothing else matches, the answer is the quoted section instead.
 */
@ApplicationScoped
public class AnswerService {

    private static final Logger LOG = Logger.getLogger(AnswerService.class);
    private static final Pattern CITATION = Pattern.compile("\\[(\\d)]");

    private static final String SYSTEM = """
            Du bist der Wissens-Assistent im Wissensportal BrainDesk der ELSTA Gruppe.
            Beantworte die Frage der Mitarbeiterin / des Mitarbeiters ausschließlich mit Hilfe der nummerierten
            Auszüge aus der Wissensdatenbank. Regeln:
            - Kurz und konkret: höchstens 6 Sätze oder eine kurze nummerierte Schrittfolge (Markdown).
            - Belege jede Aussage mit der Nummer des Auszugs in eckigen Klammern, z. B. [1] oder [2].
            - Steht die Antwort nicht in den Auszügen, antworte genau mit: NO_ANSWER
            - Erfinde keine Schritte, Programme oder Telefonnummern.
            - Duzen. Antworte in der angegebenen Sprache, auch wenn die Auszüge in einer anderen Sprache sind.
            """;

    @Inject
    SemanticSearch search;

    @Inject
    LlmText llm;

    @Inject
    MarkdownRenderer markdown;

    @TemplateData
    public record Source(int number, long articleId, String title, String heading) {
    }

    /** @param html rendered answer; aiGenerated = written by the LLM (must be labelled as such) */
    @TemplateData
    public record Answer(String html, List<Source> sources, boolean aiGenerated) {
    }

    /** @return null if nothing relevant was found */
    public Answer answer(String question, VisibilityFilter f) {
        if (question == null || question.trim().length() < 3 || !search.isAvailable()) {
            return null;
        }
        List<SemanticSearch.ChunkHit> hits = search.chunksForQuery(question, 8, f).stream().limit(4).toList();
        if (hits.isEmpty()) {
            return null;
        }
        List<SemanticSearch.ChunkHit> shareable = hits.stream()
                .filter(h -> h.visibility() != Visibility.CONFIDENTIAL).toList();
        if (llm.isLive() && !shareable.isEmpty()) {
            try {
                Answer a = llmAnswer(question, shareable);
                if (a != null) {
                    return a;
                }
            } catch (RuntimeException e) {
                LOG.warn("LLM answer failed – showing extract instead", e);
            }
        }
        return extract(hits);
    }

    private Answer llmAnswer(String question, List<SemanticSearch.ChunkHit> hits) {
        StringBuilder sb = new StringBuilder();
        sb.append("Antwortsprache: ").append(LlmText.languageName(I18n.lang())).append("\n\n");
        sb.append("Frage: ").append(question.trim()).append("\n\nAuszüge:\n");
        for (int i = 0; i < hits.size(); i++) {
            SemanticSearch.ChunkHit h = hits.get(i);
            sb.append('[').append(i + 1).append("] ").append(h.articleTitle());
            if (h.heading() != null) {
                sb.append(" – ").append(h.heading());
            }
            sb.append('\n').append(h.content()).append("\n\n");
        }
        String text = llm.chat(SYSTEM, sb.toString()).trim();
        if (text.isEmpty() || text.contains("NO_ANSWER")) {
            return null;
        }
        // only list the sources the answer actually cites (fallback: all)
        Set<Integer> cited = new TreeSet<>();
        Matcher m = CITATION.matcher(text);
        while (m.find()) {
            cited.add(Integer.parseInt(m.group(1)));
        }
        List<Source> sources = new ArrayList<>();
        for (int i = 0; i < hits.size(); i++) {
            if (cited.isEmpty() || cited.contains(i + 1)) {
                SemanticSearch.ChunkHit h = hits.get(i);
                sources.add(new Source(i + 1, h.articleId(), h.articleTitle(), h.heading()));
            }
        }
        return new Answer(markdown.render(text), sources, true);
    }

    /** Without LLM: best section as extract, plus the other matching articles as further sources. */
    private Answer extract(List<SemanticSearch.ChunkHit> hits) {
        // a one-line intro is a poor answer -> prefer the best section with some substance
        SemanticSearch.ChunkHit best = hits.stream().filter(h -> h.content().length() >= 150).findFirst()
                .orElse(hits.get(0));
        String content = best.content();
        if (content.length() > 700) {
            int cut = content.lastIndexOf("\n", 700);
            content = content.substring(0, cut > 300 ? cut : 700).trim() + " …";
        }
        String md = (best.heading() != null ? "**" + best.heading() + "**\n\n" : "") + content;
        List<Source> sources = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int n = 1;
        List<SemanticSearch.ChunkHit> ordered = new ArrayList<>(hits);
        ordered.remove(best);
        ordered.add(0, best); // the quoted section is source [1]
        for (SemanticSearch.ChunkHit h : ordered) {
            if (seen.add(h.articleId())) {
                sources.add(new Source(n++, h.articleId(), h.articleTitle(), h.heading()));
            }
        }
        return new Answer(markdown.render(md), sources, false);
    }
}
