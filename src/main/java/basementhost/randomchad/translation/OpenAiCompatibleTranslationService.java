package basementhost.randomchad.translation;

import basementhost.randomchad.ChadchatPlugin;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class OpenAiCompatibleTranslationService implements TranslationService {

	private final ChadchatPlugin plugin;

	public OpenAiCompatibleTranslationService(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public TranslationResult translate(String text, String targetLanguage) {
		try {
			String baseUrl = plugin.getConfig().getString("translation.provider.base-url", "https://api.openai.com");
			String apiKey = plugin.getConfig().getString("translation.provider.api-key", "");
			String model = plugin.getConfig().getString("translation.provider.model", "gpt-4o-mini");
			int timeoutMillis = plugin.getConfig().getInt("translation.request.timeout-millis", 5000);

			if (apiKey == null || apiKey.isBlank()) {
				return TranslationResult.failure(text, targetLanguage, "Translation API key is missing");
			}

			String endpoint = normalizeBaseUrl(baseUrl) + "/v1/chat/completions";

			String systemPrompt = """
					You are a translation engine for a Minecraft server chat plugin.
					Translate the user's message into the requested target language.
					Rules:
					- Output ONLY the translated text
					- Do not explain anything
					- Do not add quotes
					- Do not add markdown
					- Do not add code blocks
					- Preserve the original meaning and tone as naturally as possible
					- Keep player slang or game-related wording natural when possible
					""";

			String userPrompt = """
					Target language: %s
					Text: %s
					""".formatted(targetLanguage, text);

			JsonObject requestBody = new JsonObject();
			requestBody.addProperty("model", model);

			boolean includeTemperature = plugin.getConfig().getBoolean("translation.request.include-temperature", false);
			double temperature = plugin.getConfig().getDouble("translation.request.temperature", 0.2);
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
			String translatedText = extractAssistantContent(responseText).trim();

			if (translatedText.isEmpty()) {
				return TranslationResult.failure(text, targetLanguage, "Translation API returned empty text");
			}

			if (plugin.isDebugSectionEnabled("translation-response")) {
				plugin.getLogger().info("Translation response: " + responseText);
			}

			return TranslationResult.success(text, translatedText, targetLanguage);
		} catch (Exception e) {
			plugin.getLogger().warning("Translation request failed: " + e.getMessage());
			return TranslationResult.failure(text, targetLanguage, "Translation request failed");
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
			throw new RuntimeException("No choices returned by translation API");
		}

		JsonObject firstChoice = choices.get(0).getAsJsonObject();
		JsonObject messageObject = firstChoice.getAsJsonObject("message");

		if (messageObject == null || !messageObject.has("content")) {
			throw new RuntimeException("No message content returned by translation API");
		}

		return messageObject.get("content").getAsString();
	}

	private String normalizeBaseUrl(String baseUrl) {
		if (baseUrl.endsWith("/")) {
			return baseUrl.substring(0, baseUrl.length() - 1);
		}
		return baseUrl;
	}
}