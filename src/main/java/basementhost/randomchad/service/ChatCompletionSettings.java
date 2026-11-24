package basementhost.randomchad.service;

import com.google.gson.JsonObject;
import org.bukkit.configuration.ConfigurationSection;

import java.net.URI;
import java.util.Locale;

record ChatCompletionSettings(URI endpoint, String model, int timeoutMillis, int completionLimit,
		String reasoningEffort, Double temperature) {
	static final int DEFAULT_OUTPUT_LIMIT = 600;
	private static final String OPENAI_BASE_URL = "https://api.openai.com";
	private static final String LUNA = "gpt-6-luna";

	static ChatCompletionSettings read(ConfigurationSection config, String section, double defaultTemperature) {
		String providerPath = section + ".provider.";
		String requestPath = section + ".request.";
		String baseUrl = config.getString(providerPath + "base-url", OPENAI_BASE_URL).trim();
		if (baseUrl.isEmpty()) {
			baseUrl = OPENAI_BASE_URL;
		}
		String configuredEndpoint = config.getString(providerPath + "endpoint", "").trim();
		URI endpoint = URI.create(configuredEndpoint.isEmpty()
				? baseUrl.replaceFirst("/+$", "") + "/v1/chat/completions"
				: configuredEndpoint);
		// The final endpoint wins because all supported providers share one provider type.
		boolean officialOpenAi = "api.openai.com".equalsIgnoreCase(endpoint.getHost());
		String defaultModel = officialOpenAi ? LUNA : "gpt-4o-mini";
		String model = config.getString(providerPath + "model", defaultModel).trim();
		if (model.isEmpty()) {
			model = defaultModel;
		}

		int completionLimit = 0;
		String reasoningEffort = "";
		if (officialOpenAi) {
			completionLimit = config.getInt(requestPath + "max-completion-tokens", DEFAULT_OUTPUT_LIMIT);
			if (completionLimit <= 0) {
				completionLimit = DEFAULT_OUTPUT_LIMIT;
			}
			reasoningEffort = config.getString(requestPath + "reasoning-effort", "").trim().toLowerCase(Locale.ROOT);
			if (reasoningEffort.isEmpty() && (model.equals(LUNA) || model.startsWith(LUNA + "-"))) {
				reasoningEffort = "none";
			}
		}

		Double temperature = null;
		if (config.getBoolean(requestPath + "include-temperature", false)
				&& (reasoningEffort.isEmpty() || reasoningEffort.equals("none"))) {
			temperature = config.getDouble(requestPath + "temperature", defaultTemperature);
		}
		return new ChatCompletionSettings(endpoint, model, config.getInt(requestPath + "timeout-millis", 5000),
				completionLimit, reasoningEffort, temperature);
	}

	JsonObject createBody() {
		JsonObject body = new JsonObject();
		body.addProperty("model", model);
		if (completionLimit > 0) {
			body.addProperty("max_completion_tokens", completionLimit);
		}
		if (!reasoningEffort.isEmpty()) {
			body.addProperty("reasoning_effort", reasoningEffort);
		}
		if (temperature != null) {
			body.addProperty("temperature", temperature);
		}
		return body;
	}
}
