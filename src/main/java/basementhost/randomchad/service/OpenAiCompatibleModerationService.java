package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.manager.ModerationApiKeyManager;
import basementhost.randomchad.model.AiModerationDecision;
import basementhost.randomchad.model.ModerationCategory;
import basementhost.randomchad.model.ModerationResult;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

public class OpenAiCompatibleModerationService implements AiModerationService {

	private final ChadchatPlugin plugin;
	private final Gson gson = new Gson();

	public OpenAiCompatibleModerationService(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public ModerationResult moderate(String playerName, String message) {
		ModerationApiKeyManager keyManager = plugin.getModerationApiKeyManager();

		if (keyManager == null || !keyManager.hasConfiguredKeys()) {
			throw new RuntimeException("AI moderation API key is missing");
		}

		int maxAttempts = 1 + Math.max(0, keyManager.getMaxRetries());
		Set<String> usedKeys = new HashSet<>();
		Exception lastFailure = null;

		for (int attempt = 1; attempt <= maxAttempts; attempt++) {
			String apiKey = keyManager.selectNextKey(usedKeys);

			if (apiKey == null) {
				if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
					plugin.getLogger().warning(
							"[Chadchat] No available AI moderation API key for attempt "
									+ attempt + "/" + maxAttempts + "."
					);
				}
				break;
			}

			usedKeys.add(apiKey);

			if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
				plugin.getLogger().info(
						"[Chadchat] AI moderation attempt "
								+ attempt + "/" + maxAttempts
								+ " using key pool strategy " + keyManager.getStrategy() + "."
				);
			}

			try {
				return doModerateOnce(playerName, message, apiKey);
			} catch (ModerationRequestException e) {
				lastFailure = e;

				if (plugin.isDebugSectionEnabled("ai-raw-response")) {
					plugin.getLogger().warning(
							"AI moderation HTTP request failed: status="
									+ e.getStatusCode()
									+ ", retryable=" + e.isRetryable()
									+ ", body=" + e.getResponseBody()
					);
				} else {
					plugin.getLogger().warning(
							"AI moderation HTTP request failed: status="
									+ e.getStatusCode()
									+ ", retryable=" + e.isRetryable()
					);
				}

				if (!e.isRetryable()) {
					throw new RuntimeException("AI moderation request failed with HTTP " + e.getStatusCode(), e);
				}

				keyManager.markKeyFailed(apiKey);

				if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
					plugin.getLogger().warning(
							"[Chadchat] AI moderation attempt "
									+ attempt + "/" + maxAttempts
									+ " failed with retryable error"
									+ " (HTTP " + e.getStatusCode() + ")"
									+ ". Trying next available key if any."
					);
				}
			} catch (SocketTimeoutException e) {
				lastFailure = e;
				plugin.getLogger().warning("AI moderation request timed out: " + e.getMessage());
				keyManager.markKeyFailed(apiKey);

				if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
					plugin.getLogger().warning(
							"[Chadchat] AI moderation attempt "
									+ attempt + "/" + maxAttempts
									+ " timed out. Trying next available key if any."
					);
				}
			} catch (IOException e) {
				lastFailure = e;
				plugin.getLogger().warning("AI moderation network request failed: " + e.getMessage());
				keyManager.markKeyFailed(apiKey);

				if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
					plugin.getLogger().warning(
							"[Chadchat] AI moderation attempt "
									+ attempt + "/" + maxAttempts
									+ " failed due to network error. Trying next available key if any."
					);
				}
			} catch (RuntimeException e) {
				lastFailure = e;
				plugin.getLogger().warning("AI moderation response parsing failed: " + e.getMessage());
				throw new RuntimeException("AI moderation response parsing failed", e);
			} catch (Exception e) {
				lastFailure = e;
				plugin.getLogger().warning("AI moderation request failed: " + e.getMessage());
				throw new RuntimeException("AI moderation request failed", e);
			}
		}

		if (lastFailure != null) {
			throw new RuntimeException("AI moderation request failed after trying available API keys", lastFailure);
		}

		throw new RuntimeException("No available AI moderation API key");
	}

	private ModerationResult doModerateOnce(String playerName, String message, String apiKey) throws Exception {
		String baseUrl = plugin.getConfig().getString("ai-moderation.provider.base-url", "https://api.openai.com");
		String model = plugin.getConfig().getString("ai-moderation.provider.model", "gpt-4o-mini");
		int timeoutMillis = plugin.getConfig().getInt("ai-moderation.request.timeout-millis", 5000);

		if (apiKey == null || apiKey.isBlank()) {
			throw new RuntimeException("AI moderation API key is missing");
		}

		// Some compatible providers use another path, such as Gemini's /v1beta/openai/.
		String configuredEndpoint = plugin.getConfig().getString("ai-moderation.provider.endpoint", "");
		String endpoint = configuredEndpoint == null || configuredEndpoint.isBlank()
				? normalizeBaseUrl(baseUrl) + "/v1/chat/completions"
				: configuredEndpoint.trim();
		String requestBody = buildRequestBody(playerName, message, model);
		String responseText = sendPostRequest(endpoint, apiKey, requestBody, timeoutMillis);
		String modelContent = extractAssistantContent(responseText);
		String cleanedContent = cleanModelContent(modelContent);

		if (plugin.isDebugSectionEnabled("ai-raw-response")) {
			plugin.getLogger().info("AI moderation raw response: " + responseText);
		}

		AiModerationDecision decision = gson.fromJson(cleanedContent, AiModerationDecision.class);
		return toModerationResult(message, decision);
	}

	private String buildRequestBody(String playerName, String message, String model) {
		String systemPrompt = """
				You are a chat moderation classifier for a Minecraft server.
				Classify the user's message into exactly one of these categories:
				SAFE, PROFANITY, ADVERTISEMENT, POLITICS
				Return ONLY valid JSON with this exact structure:
				{"flagged":true|false,"category":"SAFE|PROFANITY|ADVERTISEMENT|POLITICS","score":0-100,"reason":"short reason"}
				Moderation rules:
				    - flagged must be true if category is not SAFE
				    - flagged must be false if category is SAFE
				    - score must be 0 for SAFE
				    - Return no markdown
				    - Return no code block
				    - Return no extra explanation
				Detection guidance:
				    - Treat intentional spelling variations, obfuscation, missing letters, repeated letters, swapped letters, or disguised forms as the likely original word if the meaning is still clear.
				    - Examples of disguised forms include profanity like "fuuck", "fuuuck", "bieach", and advertisement words like "discod", "discrod", if they are likely attempts to bypass moderation.
				    - Judge based on intended meaning, not only exact spelling.
				    - If a word strongly appears to be a disguised profanity or disguised advertisement term, classify it accordingly.
				    - If the message is ambiguous and not clearly harmful, classify it as SAFE.
				    - For ADVERTISEMENT, focus on attempts to promote servers, platforms, groups, contact methods, links, IPs, Discord communities, or external destinations.
				    - For POLITICS, focus on political slogans, sensitive political topics, incitement, propaganda, or politically charged statements.
				""";

		String userPrompt = """
				Player: %s
				Message: %s
				Decide whether this message is SAFE, PROFANITY, ADVERTISEMENT, or POLITICS.
				""".formatted(playerName, message);

		JsonObject requestBody = new JsonObject();
		requestBody.addProperty("model", model);

		boolean includeTemperature = plugin.getConfig().getBoolean("ai-moderation.request.include-temperature", false);
		double temperature = plugin.getConfig().getDouble("ai-moderation.request.temperature", 1.0);
		if (includeTemperature) {
			requestBody.addProperty("temperature", temperature);
		}

		JsonArray messages = new JsonArray();

		JsonObject systemMessage = new JsonObject();
		systemMessage.addProperty("role", "system");
		systemMessage.addProperty("content", systemPrompt);
		messages.add(systemMessage);

		JsonObject userMessage = new JsonObject();
		userMessage.addProperty("role", "user");
		userMessage.addProperty("content", userPrompt);
		messages.add(userMessage);

		requestBody.add("messages", messages);

		return requestBody.toString();
	}

	private String sendPostRequest(String endpoint, String apiKey, String body, int timeoutMillis) throws Exception {
		HttpURLConnection connection = (HttpURLConnection) URI.create(endpoint).toURL().openConnection();

		connection.setRequestMethod("POST");
		connection.setRequestProperty("Authorization", "Bearer " + apiKey);
		connection.setRequestProperty("Content-Type", "application/json");
		connection.setDoOutput(true);
		connection.setConnectTimeout(timeoutMillis);
		connection.setReadTimeout(timeoutMillis);

		try (OutputStream os = connection.getOutputStream()) {
			byte[] input = body.getBytes(StandardCharsets.UTF_8);
			os.write(input);
		}

		int responseCode = connection.getResponseCode();
		String responseBody = readResponseBody(connection, responseCode);

		if (responseCode < 200 || responseCode >= 300) {
			throw new ModerationRequestException(
					"HTTP " + responseCode,
					responseCode,
					responseBody,
					isRetryableHttpStatus(responseCode)
			);
		}

		return responseBody;
	}

	private String readResponseBody(HttpURLConnection connection, int responseCode) throws IOException {
		InputStream stream = responseCode >= 200 && responseCode < 300
				? connection.getInputStream()
				: connection.getErrorStream();

		if (stream == null) {
			return "";
		}

		StringBuilder response = new StringBuilder();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				response.append(line);
			}
		}

		return response.toString();
	}

	private String extractAssistantContent(String responseText) {
		JsonObject root = JsonParser.parseString(responseText).getAsJsonObject();
		JsonArray choices = root.getAsJsonArray("choices");
		if (choices == null || choices.isEmpty()) {
			throw new RuntimeException("No choices returned by AI API");
		}

		JsonObject firstChoice = choices.get(0).getAsJsonObject();
		JsonObject messageObject = firstChoice.getAsJsonObject("message");
		if (messageObject == null || !messageObject.has("content")) {
			throw new RuntimeException("No message content returned by AI API");
		}

		return messageObject.get("content").getAsString();
	}

	private ModerationResult toModerationResult(String originalMessage, AiModerationDecision decision) {
		if (decision == null || decision.getCategory() == null) {
			throw new RuntimeException("AI moderation returned invalid decision");
		}

		ModerationCategory category;
		try {
			category = ModerationCategory.valueOf(decision.getCategory().toUpperCase());
		} catch (IllegalArgumentException e) {
			throw new RuntimeException("AI moderation returned unknown category: " + decision.getCategory(), e);
		}

		boolean flagged = decision.isFlagged();
		if (category == ModerationCategory.SAFE) {
			flagged = false;
		}

		int score = Math.max(0, Math.min(100, decision.getScore()));
		if (category == ModerationCategory.SAFE) {
			score = 0;
		}

		String reason = decision.getReason();
		if (reason == null || reason.isBlank()) {
			reason = "AI moderation result";
		}

		return new ModerationResult(
				flagged,
				flagged,
				category,
				score,
				reason,
				originalMessage,
				originalMessage,
				flagged ? "***" : originalMessage
		);
	}

	private String normalizeBaseUrl(String baseUrl) {
		if (baseUrl == null || baseUrl.isBlank()) {
			return "https://api.openai.com";
		}
		if (baseUrl.endsWith("/")) {
			return baseUrl.substring(0, baseUrl.length() - 1);
		}
		return baseUrl;
	}

	private String cleanModelContent(String content) {
		if (content == null) {
			return "";
		}

		String cleaned = content.trim();

		if (cleaned.startsWith("```json")) {
			cleaned = cleaned.substring(7).trim();
		} else if (cleaned.startsWith("```")) {
			cleaned = cleaned.substring(3).trim();
		}

		if (cleaned.endsWith("```")) {
			cleaned = cleaned.substring(0, cleaned.length() - 3).trim();
		}

		return cleaned;
	}

	private boolean isRetryableHttpStatus(int statusCode) {
		return statusCode == 408
				|| statusCode == 429
				|| statusCode == 500
				|| statusCode == 502
				|| statusCode == 503
				|| statusCode == 504;
	}

	private static class ModerationRequestException extends Exception {
		private final int statusCode;
		private final String responseBody;
		private final boolean retryable;

		public ModerationRequestException(String message, int statusCode, String responseBody, boolean retryable) {
			super(message);
			this.statusCode = statusCode;
			this.responseBody = responseBody;
			this.retryable = retryable;
		}

		public int getStatusCode() {
			return statusCode;
		}

		public String getResponseBody() {
			return responseBody;
		}

		public boolean isRetryable() {
			return retryable;
		}
	}
}
