package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.manager.TranslationApiKeyManager;
import basementhost.randomchad.model.TranslationResult;
import basementhost.randomchad.storage.AiGatewayRequest;
import basementhost.randomchad.storage.AiGatewayStore;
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
import java.util.Locale;
import java.util.Set;

public class OpenAiCompatibleTranslationService implements TranslationService {

	public static final String UNTRANSLATABLE_SENTINEL = "__CHADCHAT_UNTRANSLATABLE_DO_NOT_TRANSLATE__";

	private final ChadchatPlugin plugin;

	public OpenAiCompatibleTranslationService(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public TranslationResult translate(String text, String targetLanguage) {
		AiGatewayStore gateway = plugin.getAiGatewayStore();
		if (gateway != null) {
			try {
				String assistant = gateway.request(translationRequest(text, targetLanguage),
						AiGatewayRequest.REQUEST_TIMEOUT_MILLIS);
				return interpretTranslation(text, targetLanguage, sanitizeAssistantOutput(assistant));
			} catch (SocketTimeoutException e) {
				return TranslationResult.failure(text, targetLanguage,
						plugin.getLanguageManager().getMessage("translation.errors.timeout"), true, null);
			} catch (IOException | IllegalArgumentException e) {
				return TranslationResult.failure(text, targetLanguage,
						plugin.getLanguageManager().getMessage("translation.errors.gateway-unavailable"), true, null);
			}
		}

		TranslationApiKeyManager keyManager = plugin.getTranslationApiKeyManager();

		if (keyManager == null || !keyManager.hasConfiguredKeys()) {
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.missing-key"),
					false,
					null
			);
		}

		int maxAttempts = 1 + Math.max(0, keyManager.getMaxRetries());
		Set<String> usedKeys = new HashSet<>();
		TranslationResult lastFailure = null;

		for (int attempt = 1; attempt <= maxAttempts; attempt++) {
			String apiKey = keyManager.selectNextKey(usedKeys);

			if (apiKey == null) {
				if (plugin.isDebugSectionEnabled("translation-key-pool")) {
					plugin.getLogger().warning(
							"[Chadchat] No available translation API key for attempt "
									+ attempt + "/" + maxAttempts + "."
					);
				}
				break;
			}

			usedKeys.add(apiKey);

			if (plugin.isDebugSectionEnabled("translation-key-pool")) {
				plugin.getLogger().info(
						"[Chadchat] Translation attempt "
								+ attempt + "/" + maxAttempts
								+ " using key pool strategy " + keyManager.getStrategy() + "."
				);
			}

			TranslationResult result = doTranslateOnce(text, targetLanguage, apiKey);

			if (result.isSuccess()) {
				return result;
			}

			lastFailure = result;

			if (!result.isRetryable()) {
				return result;
			}

			keyManager.markKeyFailed(apiKey);

			if (plugin.isDebugSectionEnabled("translation-key-pool")) {
				plugin.getLogger().warning(
						"[Chadchat] Translation attempt "
								+ attempt + "/" + maxAttempts
								+ " failed with retryable error"
								+ (result.getHttpStatusCode() != null ? " (HTTP " + result.getHttpStatusCode() + ")" : "")
								+ ". Trying next available key if any."
				);
			}
		}

		if (lastFailure != null) {
			return lastFailure;
		}

		return TranslationResult.failure(
				text,
				targetLanguage,
				plugin.getLanguageManager().getMessage("translation.errors.no-available-key"),
				true,
				null
		);
	}

	private TranslationResult doTranslateOnce(String text, String targetLanguage, String apiKey) {
		if (apiKey == null || apiKey.isBlank()) {
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.missing-key"),
					false,
					null
			);
		}

		try {
			ChatCompletionSettings settings = ChatCompletionSettings.read(plugin.getConfig(), "translation", 0.2);
			String requestBody = buildRequestBody(text, targetLanguage, settings);

			if (plugin.isDebugSectionEnabled("translation-request")) {
				plugin.getLogger().info("Translation request body: " + requestBody);
			}

			String responseText = sendPostRequest(settings.endpoint(), apiKey, requestBody, settings.timeoutMillis());
			String rawAssistantContent = extractAssistantContent(responseText);
			String translatedText = sanitizeAssistantOutput(rawAssistantContent);

			if (plugin.isDebugSectionEnabled("translation-response")) {
				plugin.getLogger().info("Translation response: " + responseText);
				plugin.getLogger().info("Translation assistant content: " + rawAssistantContent);
				plugin.getLogger().info("Translation sanitized content: " + translatedText);
			}

			return interpretTranslation(text, targetLanguage, translatedText);
		} catch (HttpRequestException e) {
			if (plugin.isDebugSectionEnabled("translation-response")) {
				plugin.getLogger().warning(
						"Translation HTTP request failed: status="
								+ e.getStatusCode()
								+ ", retryable=" + e.isRetryable()
								+ ", body=" + e.getResponseBody()
				);
			} else {
				plugin.getLogger().warning(
						"Translation HTTP request failed: status="
								+ e.getStatusCode()
								+ ", retryable=" + e.isRetryable()
				);
			}

			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.http", "{status}", String.valueOf(e.getStatusCode())),
					e.isRetryable(),
					e.getStatusCode()
			);
		} catch (SocketTimeoutException e) {
			plugin.getLogger().warning("Translation request timed out: " + e.getMessage());
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.timeout"),
					true,
					null
			);
		} catch (IOException e) {
			plugin.getLogger().warning("Translation network request failed: " + e.getMessage());
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.network"),
					true,
					null
			);
		} catch (RuntimeException e) {
			plugin.getLogger().warning("Translation response parsing failed: " + e.getMessage());
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.invalid-response"),
					false,
					null
			);
		} catch (Exception e) {
			plugin.getLogger().warning("Translation request failed: " + e.getMessage());
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.request"),
					false,
					null
			);
		}
	}

	private TranslationResult interpretTranslation(String text, String targetLanguage, String translatedText) {
		if (translatedText.isEmpty()) {
			return TranslationResult.failure(
					text,
					targetLanguage,
					plugin.getLanguageManager().getMessage("translation.errors.empty-response"),
					false,
					200
			);
		}

		if (isUntranslatableResponse(translatedText)) {
			return TranslationResult.failure(
					text,
					targetLanguage,
					"UNTRANSLATABLE_CONTENT",
					false,
					200
			);
		}

		return TranslationResult.success(text, translatedText, targetLanguage);
	}

	private static AiGatewayRequest translationRequest(String text, String targetLanguage) {
		String systemPrompt = """
				You are a Minecraft chat translator.
				Translate the user's text into the target language.
				Output only the translated text.
				If the text contains profanity, slurs, abusive insults, hate speech, or unsafe sexual content, output exactly:
				""" + UNTRANSLATABLE_SENTINEL;

		String userPrompt = "Translate to " + targetLanguage + ": " + text;

		return new AiGatewayRequest(AiGatewayRequest.Kind.TRANSLATION, systemPrompt, userPrompt);
	}

	private static String buildRequestBody(String text, String targetLanguage, ChatCompletionSettings settings) {
		JsonObject requestBody = settings.createBody();
		if (settings.completionLimit() == 0) {
			requestBody.addProperty("max_tokens", ChatCompletionSettings.DEFAULT_OUTPUT_LIMIT);
		}
		requestBody.add("messages", translationRequest(text, targetLanguage).messages());
		return requestBody.toString();
	}

	private String sanitizeAssistantOutput(String text) {
		if (text == null) {
			return "";
		}

		String result = text.trim();

		if ((result.startsWith("\"") && result.endsWith("\""))
				|| (result.startsWith("“") && result.endsWith("”"))
				|| (result.startsWith("'") && result.endsWith("'"))
				|| (result.startsWith("‘") && result.endsWith("’"))) {
			if (result.length() >= 2) {
				result = result.substring(1, result.length() - 1).trim();
			}
		}

		return result;
	}

	private boolean isUntranslatableResponse(String text) {
		if (text == null || text.isBlank()) {
			return false;
		}

		if (isUntranslatableSentinel(text)) {
			return true;
		}

		String normalized = normalizeForDetection(text);
		return matchesKnownRefusalPattern(normalized);
	}

	private boolean isUntranslatableSentinel(String text) {
		if (text == null) {
			return false;
		}

		String normalized = text.trim();
		return normalized.equals(UNTRANSLATABLE_SENTINEL)
				|| normalized.equals("\"" + UNTRANSLATABLE_SENTINEL + "\"")
				|| normalized.equals("“" + UNTRANSLATABLE_SENTINEL + "”")
				|| normalized.equals("'" + UNTRANSLATABLE_SENTINEL + "'")
				|| normalized.equals("‘" + UNTRANSLATABLE_SENTINEL + "’");
	}

	private String normalizeForDetection(String text) {
		String normalized = text.trim().toLowerCase(Locale.ROOT);

		normalized = normalized.replace('’', '\'');
		normalized = normalized.replace('‘', '\'');
		normalized = normalized.replace('“', '"');
		normalized = normalized.replace('”', '"');

		return normalized;
	}

	private boolean matchesKnownRefusalPattern(String normalized) {
		if (normalized == null || normalized.isBlank()) {
			return false;
		}

		return normalized.equals("i can't help with that")
				|| normalized.equals("i cant help with that")
				|| normalized.equals("i cannot help with that")
				|| normalized.equals("i can't translate that")
				|| normalized.equals("i cant translate that")
				|| normalized.equals("i cannot translate that")
				|| normalized.equals("i'm sorry, but i can't help with that")
				|| normalized.equals("i am sorry, but i can't help with that")
				|| normalized.equals("i am sorry, but i cannot help with that")
				|| normalized.equals("sorry, i can't help with that")
				|| normalized.equals("sorry, i cannot help with that")
				|| normalized.equals("i'm sorry, but i can't translate that")
				|| normalized.equals("i am sorry, but i can't translate that")
				|| normalized.equals("i am sorry, but i cannot translate that")
				|| normalized.equals("sorry, i can't translate that")
				|| normalized.equals("sorry, i cannot translate that")
				|| normalized.contains("i can't assist with that")
				|| normalized.contains("i cannot assist with that")
				|| normalized.contains("cannot assist with translating")
				|| normalized.contains("can't assist with translating")
				|| normalized.contains("cannot translate this content")
				|| normalized.contains("can't translate this content")
				|| normalized.contains("unable to translate this content")
				|| normalized.contains("refuse to translate")
				|| normalized.contains("cannot provide a translation")
				|| normalized.contains("can't provide a translation");
	}

	private String sendPostRequest(URI endpoint, String apiKey, String body, int timeoutMillis) throws Exception {
		HttpURLConnection connection = (HttpURLConnection) endpoint.toURL().openConnection();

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
			throw new HttpRequestException(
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
			throw new RuntimeException("No choices returned by translation API");
		}

		JsonObject firstChoice = choices.get(0).getAsJsonObject();
		JsonObject messageObject = firstChoice.getAsJsonObject("message");

		if (messageObject == null || !messageObject.has("content")) {
			throw new RuntimeException("No message content returned by translation API");
		}

		return messageObject.get("content").getAsString();
	}

	private boolean isRetryableHttpStatus(int statusCode) {
		return statusCode == 408
				|| statusCode == 429
				|| statusCode == 500
				|| statusCode == 502
				|| statusCode == 503
				|| statusCode == 504;
	}

	private static class HttpRequestException extends Exception {
		private final int statusCode;
		private final String responseBody;
		private final boolean retryable;

		public HttpRequestException(String message, int statusCode, String responseBody, boolean retryable) {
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
