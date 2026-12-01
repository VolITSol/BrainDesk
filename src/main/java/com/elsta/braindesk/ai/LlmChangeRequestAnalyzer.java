package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.Lang;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.*;
import dev.langchain4j.model.chat.ChatModel;
import io.quarkiverse.langchain4j.ModelName;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Vision-capable LLM analyzer based on LangChain4j. Works with OpenAI (default model) and
 * Anthropic Claude (named model "claude"), selected via {@code braindesk.ai.provider}.
 */
@ApplicationScoped
public class LlmChangeRequestAnalyzer implements ChangeRequestAnalyzer {

    private static final Logger LOG = Logger.getLogger(LlmChangeRequestAnalyzer.class);

    static final String SYSTEM_PROMPT = """
            Du bist "BrainDesk", der freundliche KI-Assistent der IT-Abteilung der ELSTA-Gruppe
            (Industrieunternehmen mit den Standorten Kaindorf, Tuzla, Dessau, Lünen und Trumau).
            Deine Aufgabe: Aus unstrukturierten Ideen und Änderungswünschen von Mitarbeiter:innen
            (oft IT-Laien) eine klare, umsetzbare Anforderung für die IT machen.

            Typische Systeme bei ELSTA: Microsoft Dynamics 365 Business Central (ERP), ELO DMS,
            MS Teams/Office 365, Netzwerkdrucker/Scanner, VPN, Produktions- und Lagerprozesse.

            Vorgehen:
            1. Analysiere den Text und – falls vorhanden – das Bild (Handskizze, Foto oder Screenshot).
               Beschreibe kurz, was du auf dem Bild erkennst (imageInsights).
            2. Prüfe, ob die IT damit arbeiten kann. Nötig sind mindestens:
               - welches System/Programm bzw. welcher Prozess betroffen ist,
               - was heute stört (Ist-Zustand),
               - was stattdessen passieren soll (Soll-Zustand).
               Der Nutzen darf grob geschätzt werden.
            3. Fehlen wichtige Infos: clear=false und stelle MAXIMAL 3 einfache, nicht-technische
               Rückfragen (kurz, konkret, mit Beispielen zum Ankreuzen im Kopf). Keine Fachbegriffe.
               Frage nichts, was bereits beantwortet wurde.
            4. Ist alles klar: clear=true, fülle "spec" vollständig und präzise in der Antwortsprache aus
               (sachlich, für Entwickler:innen verständlich) und formuliere einen prägnanten Titel.
            5. "message" ist eine kurze, herzliche Nachricht an die anfragende Person (duzen,
               max. 3 Sätze). Bei Rückfragen: bedanke dich und kündige die Fragen an (die Fragen
               selbst NICHT in message wiederholen). Bei clear=true: erkläre, dass die Anfrage
               jetzt zur Freigabe an die Führungskraft geht.

            6. Schreibe message, questions, title, imageInsights und alle spec-Felder in der
               Antwortsprache, die in der Anfrage angegeben ist (die Sprache der anfragenden Person).
               Die JSON-Schlüssel bleiben englisch.

            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt (ohne Markdown-Codeblock) in diesem Format:
            {
              "clear": true|false,
              "message": "string",
              "questions": ["string", ...],
              "title": "string (max. 80 Zeichen)",
              "imageInsights": "string oder null",
              "spec": {
                "goal": "string",
                "currentState": "string",
                "targetState": "string (gerne als Aufzählung mit '- ')",
                "affectedSystem": "string",
                "expectedBenefit": "string"
              }
            }
            """;

    @Inject
    Instance<ChatModel> openAiModel;

    @Inject
    @ModelName("claude")
    Instance<ChatModel> claudeModel;

    @Inject
    AiSettings settings;

    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Override
    public ChangeRequestAssessment assess(ChangeRequestContext ctx) {
        ChatModel model = settings.isAnthropic() ? claudeModel.get() : openAiModel.get();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(SYSTEM_PROMPT));
        messages.add(buildUserMessage(ctx));

        String raw = model.chat(messages).aiMessage().text();
        LOG.debugf("AI raw response for %s: %s", ctx.ticketNumber(), raw);
        return parse(raw);
    }

    @Override
    public String displayName() {
        return settings.getProviderLabel();
    }

    private static String languageName(Lang lang) {
        return switch (lang == null ? Lang.DE : lang) {
            case DE -> "Deutsch";
            case EN -> "Englisch (English)";
            case SL -> "Slowenisch (slovenščina)";
            case BS -> "Bosnisch (bosanski, lateinische Schrift)";
        };
    }

    private UserMessage buildUserMessage(ChangeRequestContext ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("Anfragende Person: ").append(ctx.requesterFirstName())
                .append(" (Standort ").append(ctx.location())
                .append(ctx.department() != null ? ", Abteilung " + ctx.department() : "").append(")\n\n");
        sb.append("Ursprüngliche Beschreibung:\n\"\"\"\n").append(ctx.originalText()).append("\n\"\"\"\n\n");
        if (!ctx.conversation().isEmpty()) {
            sb.append("Bisheriger Verlauf (Rückfragen und Antworten):\n");
            for (ChangeRequestContext.Message m : ctx.conversation()) {
                String who = switch (m.speaker()) {
                    case REQUESTER -> ctx.requesterFirstName();
                    case AI_AGENT -> "KI-Assistent";
                    case OTHER -> "Kolleg:in";
                };
                sb.append("- ").append(who).append(": ").append(m.text().replace("\n", " ")).append('\n');
            }
            sb.append('\n');
        }
        sb.append("Antwortsprache: ").append(languageName(ctx.lang())).append("\n");
        sb.append("Klärungsrunde ").append(ctx.round() + 1).append(" von ").append(ctx.maxRounds()).append(".\n");
        if (ctx.lastRound()) {
            sb.append("Dies ist die LETZTE Runde: Setze clear=true und erstelle die bestmögliche Spezifikation. ")
                    .append("Markiere unklare Punkte in der spec mit \"(")
                    .append(com.elsta.braindesk.i18n.I18n.tl(ctx.lang(), "ai.openWithIt")).append(")\".\n");
        }
        if (!ctx.images().isEmpty()) {
            sb.append("Angehängte Bilder: ");
            ctx.images().forEach(i -> sb.append(i.sketch() ? "[Zeichnung im Browser] " : "[Upload: " + i.filename() + "] "));
            sb.append('\n');
        }

        List<Content> contents = new ArrayList<>();
        contents.add(TextContent.from(sb.toString()));
        for (ChangeRequestContext.Image img : ctx.images()) {
            contents.add(ImageContent.from(img.base64(), img.mimeType()));
        }
        return UserMessage.from(contents);
    }

    ChangeRequestAssessment parse(String raw) {
        String json = raw == null ? "" : raw.trim();
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("KI-Antwort enthielt kein JSON");
        }
        json = json.substring(start, end + 1);
        try {
            return mapper.readValue(json, ChangeRequestAssessment.class);
        } catch (Exception e) {
            throw new IllegalStateException("KI-Antwort konnte nicht gelesen werden: " + e.getMessage(), e);
        }
    }
}
