package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.TranslationCacheEntry;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class TranslationCacheManager {

	private final ChadchatPlugin plugin;
	private final Map<String, TranslationCacheEntry> cache = new LinkedHashMap<>();
	private final long expireMillis;
	private final int maxSize;

	public TranslationCacheManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		long expireMinutes = plugin.getConfig().getLong("translation.cache.expire-minutes", 60);
		this.expireMillis = expireMinutes * 60L * 1000L;
		this.maxSize = Math.max(1, plugin.getConfig().getInt("translation.cache.max-size", 1000));
	}

	public String buildCacheKey(String messageId, String targetLanguage) {
		return messageId + "::" + targetLanguage.toLowerCase();
	}

	public String getCachedTranslation(String messageId, String targetLanguage) {
		if (!isCacheEnabled()) {
			return null;
		}

		cleanupExpiredEntries();

		String key = buildCacheKey(messageId, targetLanguage);
		TranslationCacheEntry entry = cache.get(key);

		if (entry == null) {
			return null;
		}

		if (isExpired(entry)) {
			cache.remove(key);
			return null;
		}

		if (plugin.isDebugSectionEnabled("translation-cache")) {
			plugin.getLogger().info("Translation cache hit: " + key);
		}

		return entry.getTranslatedText();
	}

	public void cacheTranslation(String messageId, String targetLanguage, String translatedText) {
		if (!isCacheEnabled()) {
			return;
		}

		if (translatedText == null || translatedText.isBlank()) {
			return;
		}

		cleanupExpiredEntries();
		trimToMaxSize();

		String key = buildCacheKey(messageId, targetLanguage);
		cache.put(key, new TranslationCacheEntry(translatedText, System.currentTimeMillis()));

		if (plugin.isDebugSectionEnabled("translation-cache")) {
			plugin.getLogger().info("Translation cache stored: " + key);
		}
	}

	private boolean isCacheEnabled() {
		return plugin.getConfig().getBoolean("translation.cache.enabled", true);
	}

	private void cleanupExpiredEntries() {
		Iterator<Map.Entry<String, TranslationCacheEntry>> iterator = cache.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<String, TranslationCacheEntry> entry = iterator.next();
			if (isExpired(entry.getValue())) {
				iterator.remove();
			}
		}
	}

	private boolean isExpired(TranslationCacheEntry entry) {
		long age = System.currentTimeMillis() - entry.getCreatedAt();
		return age > expireMillis;
	}

	private void trimToMaxSize() {
		while (cache.size() >= maxSize) {
			Iterator<String> iterator = cache.keySet().iterator();
			if (!iterator.hasNext()) {
				return;
			}
			iterator.next();
			iterator.remove();
		}
	}
}