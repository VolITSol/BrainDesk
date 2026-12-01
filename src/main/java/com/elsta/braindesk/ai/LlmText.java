package com.elsta.braindesk.ai;

import com.elsta.braindesk.i18n.Lang;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import io.quarkiverse.langchain4j.ModelName;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.List;

/** Plain text completions with the configured provider (OpenAI or Anthropic). Only usable if {@link #isLive()}. */
@ApplicationScoped
public class LlmText {

    @Inject
    Instance<ChatModel> openAiModel;

    @Inject
    @ModelName("claude")
    Instance<ChatModel> claudeModel;

    @Inject
    AiSettings settings;

    public boolean isLive() {
        return settings.isLive();
    }

    public String chat(String system, String user) {
        ChatModel model = settings.isAnthropic() ? claudeModel.get() : openAiModel.get();
        return model.chat(List.of(SystemMessage.from(system), UserMessage.from(user))).aiMessage().text();
    }

    /** Language name for prompts ("Antworte auf …"). */
    public static String languageName(Lang lang) {
        return switch (lang == null ? Lang.DE : lang) {
            case DE -> "Deutsch";
            case EN -> "Englisch (English)";
            case SL -> "Slowenisch (slovenščina)";
            case BS -> "Bosnisch (bosanski, lateinische Schrift)";
        };
    }
}
