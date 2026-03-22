package basementhost.randomchad.translation;

public class TranslationCacheEntry {

	private final String translatedText;
	private final long createdAt;

	public TranslationCacheEntry(String translatedText, long createdAt) {
		this.translatedText = translatedText;
		this.createdAt = createdAt;
	}

	public String getTranslatedText() {
		return translatedText;
	}

	public long getCreatedAt() {
		return createdAt;
	}
}