package basementhost.randomchad.translation;

public class TranslationResult {

	private final boolean success;
	private final String originalText;
	private final String translatedText;
	private final String targetLanguage;
	private final String errorMessage;
	private final boolean retryable;
	private final Integer httpStatusCode;

	public TranslationResult(
			boolean success,
			String originalText,
			String translatedText,
			String targetLanguage,
			String errorMessage
	) {
		this(success, originalText, translatedText, targetLanguage, errorMessage, false, null);
	}

	public TranslationResult(
			boolean success,
			String originalText,
			String translatedText,
			String targetLanguage,
			String errorMessage,
			boolean retryable,
			Integer httpStatusCode
	) {
		this.success = success;
		this.originalText = originalText;
		this.translatedText = translatedText;
		this.targetLanguage = targetLanguage;
		this.errorMessage = errorMessage;
		this.retryable = retryable;
		this.httpStatusCode = httpStatusCode;
	}

	public boolean isSuccess() {
		return success;
	}

	public String getOriginalText() {
		return originalText;
	}

	public String getTranslatedText() {
		return translatedText;
	}

	public String getTargetLanguage() {
		return targetLanguage;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public boolean isRetryable() {
		return retryable;
	}

	public Integer getHttpStatusCode() {
		return httpStatusCode;
	}

	public static TranslationResult success(String originalText, String translatedText, String targetLanguage) {
		return new TranslationResult(
				true,
				originalText,
				translatedText,
				targetLanguage,
				null,
				false,
				200
		);
	}

	public static TranslationResult failure(String originalText, String targetLanguage, String errorMessage) {
		return new TranslationResult(
				false,
				originalText,
				null,
				targetLanguage,
				errorMessage,
				false,
				null
		);
	}

	public static TranslationResult failure(
			String originalText,
			String targetLanguage,
			String errorMessage,
			boolean retryable,
			Integer httpStatusCode
	) {
		return new TranslationResult(
				false,
				originalText,
				null,
				targetLanguage,
				errorMessage,
				retryable,
				httpStatusCode
		);
	}
}