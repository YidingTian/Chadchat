package basementhost.randomchad;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.entity.Player;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class OpenAiCompatibleModerationService implements AiModerationService {

	private final ChadchatPlugin plugin;
	private final Gson gson = new Gson();

	public OpenAiCompatibleModerationService(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public ModerationResult moderate(Player player, String message) {
		try {
			String baseUrl = plugin.getConfig().getString("ai-moderation.provider.base-url", "https://api.openai.com");
			String apiKey = plugin.getConfig().getString("ai-moderation.provider.api-key", "");
			String model = plugin.getConfig().getString("ai-moderation.provider.model", "gpt-4o-mini");
			int timeoutMillis = plugin.getConfig().getInt("ai-moderation.request.timeout-millis", 5000);
			if (apiKey == null || apiKey.isBlank()) {
				throw new RuntimeException("AI moderation API key is missing");
			}
			String endpoint = normalizeBaseUrl(baseUrl) + "/v1/chat/completions";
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
			""".formatted(player.getName(), message);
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
			String responseText = sendPostRequest(endpoint, apiKey, requestBody.toString(), timeoutMillis);
			String modelContent = extractAssistantContent(responseText);
			String cleanedContent = cleanModelContent(modelContent);
			if (plugin.isDebugSectionEnabled("ai-raw-response")) {
				plugin.getLogger().info("AI moderation raw response: " + responseText);
			}
			AiModerationDecision decision = gson.fromJson(cleanedContent, AiModerationDecision.class);
			return toModerationResult(message, decision);
		} catch (Exception e) {
			plugin.getLogger().warning("AI moderation request failed: " + e.getMessage());
			throw new RuntimeException("AI moderation request failed", e);
		}
	}

	private String sendPostRequest(String endpoint, String apiKey, String body, int timeoutMillis) throws Exception {
		URL url = new URL(endpoint);
		HttpURLConnection connection = (HttpURLConnection) url.openConnection();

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
		BufferedReader reader;

		if (responseCode >= 200 && responseCode < 300) {
			reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8));
		} else {
			reader = new BufferedReader(new InputStreamReader(connection.getErrorStream(), StandardCharsets.UTF_8));
		}

		StringBuilder response = new StringBuilder();
		String line;
		while ((line = reader.readLine()) != null) {
			response.append(line);
		}
		reader.close();

		if (responseCode < 200 || responseCode >= 300) {
			throw new RuntimeException("HTTP " + responseCode + ": " + response);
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

	private ModerationResult createFallbackSafeResult(String message, String reason) {
		return new ModerationResult(
				false,
				false,
				ModerationCategory.SAFE,
				0,
				reason,
				message,
				message,
				message
		);
	}

	private String normalizeBaseUrl(String baseUrl) {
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
}