package com.elsta.braindesk.ai;

import io.quarkus.qute.TemplateData;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Resolves which AI backend is active. Accessible in templates via {@code {inject:aiSettings...}}.
 */
@Named("aiSettings")
@ApplicationScoped
@TemplateData
public class AiSettings {

    public enum Mode { AUTO, LIVE, MOCK }

    /** Placeholder used in application.properties when no API key is provided. */
    public static final String NOT_CONFIGURED = "not-configured";

    @ConfigProperty(name = "braindesk.ai.mode", defaultValue = "auto")
    String mode;

    @ConfigProperty(name = "braindesk.ai.provider", defaultValue = "openai")
    String provider;

    @ConfigProperty(name = "braindesk.ai.max-clarification-rounds", defaultValue = "3")
    int maxClarificationRounds;

    public boolean isLive() {
        return switch (Mode.valueOf(mode.trim().toUpperCase())) {
            case MOCK -> false;
            case LIVE -> true;
            case AUTO -> hasApiKey();
        };
    }

    public boolean isAnthropic() {
        return "anthropic".equalsIgnoreCase(provider.trim()) || "claude".equalsIgnoreCase(provider.trim());
    }

    public String getProviderLabel() {
        if (!isLive()) {
            return "Demo-Modus (ohne API-Key)";
        }
        return isAnthropic() ? "Anthropic " + modelName() : "OpenAI " + modelName();
    }

    public int getMaxClarificationRounds() {
        return maxClarificationRounds;
    }

    public String modelName() {
        String key = isAnthropic()
                ? "quarkus.langchain4j.anthropic.claude.chat-model.model-name"
                : "quarkus.langchain4j.openai.chat-model.model-name";
        return ConfigProvider.getConfig().getOptionalValue(key, String.class).orElse("");
    }

    private boolean hasApiKey() {
        String key = isAnthropic()
                ? "quarkus.langchain4j.anthropic.claude.api-key"
                : "quarkus.langchain4j.openai.api-key";
        String value = ConfigProvider.getConfig().getOptionalValue(key, String.class).orElse("");
        return !value.isBlank() && !"dummy".equals(value) && !NOT_CONFIGURED.equals(value);
    }
}
