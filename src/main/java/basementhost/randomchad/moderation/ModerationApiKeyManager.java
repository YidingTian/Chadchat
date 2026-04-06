package basementhost.randomchad.moderation;

import basementhost.randomchad.ChadchatPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public class ModerationApiKeyManager {

	private final ChadchatPlugin plugin;
	private final Map<String, Long> cooldownUntilByKey = new HashMap<>();

	private List<String> apiKeys = new ArrayList<>();
	private String strategy = "round-robin";
	private int maxRetries = 2;
	private long cooldownMillis = 60_000L;
	private int nextIndex = 0;

	public ModerationApiKeyManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		reload();
	}

	public synchronized void reload() {
		this.strategy = plugin.getConfig().getString(
				"ai-moderation.provider.key-selection.strategy",
				"round-robin"
		);

		if (this.strategy == null || this.strategy.isBlank()) {
			this.strategy = "round-robin";
		} else {
			this.strategy = this.strategy.trim().toLowerCase();
		}

		this.maxRetries = Math.max(
				0,
				plugin.getConfig().getInt("ai-moderation.provider.key-selection.max-retries", 2)
		);

		int cooldownSeconds = Math.max(
				1,
				plugin.getConfig().getInt("ai-moderation.provider.key-selection.cooldown-seconds", 60)
		);
		this.cooldownMillis = cooldownSeconds * 1000L;

		this.apiKeys = loadConfiguredKeys();
		this.nextIndex = 0;
		this.cooldownUntilByKey.clear();

		if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
			plugin.getLogger().info(
					"[Chadchat] ModerationApiKeyManager reloaded: keys="
							+ apiKeys.size()
							+ ", strategy=" + strategy
							+ ", maxRetries=" + maxRetries
							+ ", cooldownSeconds=" + cooldownSeconds
			);
		}
	}

	public synchronized boolean hasConfiguredKeys() {
		return !apiKeys.isEmpty();
	}

	public synchronized int getMaxRetries() {
		return maxRetries;
	}

	public synchronized String getStrategy() {
		return strategy;
	}

	public synchronized int getConfiguredKeyCount() {
		return apiKeys.size();
	}

	public synchronized String selectNextKey(java.util.Set<String> excludedKeys) {
		if (apiKeys.isEmpty()) {
			debug("No AI moderation API keys configured.");
			return null;
		}

		java.util.Set<String> safeExcludedKeys = excludedKeys == null ? new HashSet<>() : excludedKeys;

		String selectedKey;
		if ("failover".equalsIgnoreCase(strategy)) {
			selectedKey = selectFailoverKey(safeExcludedKeys);
		} else {
			selectedKey = selectRoundRobinKey(safeExcludedKeys);
		}

		if (selectedKey == null) {
			debug("No available AI moderation API key after filtering cooldown and excluded keys.");
		}

		return selectedKey;
	}

	public synchronized void markKeyFailed(String apiKey) {
		if (apiKey == null || apiKey.isBlank()) {
			return;
		}

		if (!apiKeys.contains(apiKey)) {
			return;
		}

		long cooldownUntil = System.currentTimeMillis() + cooldownMillis;
		cooldownUntilByKey.put(apiKey, cooldownUntil);

		int keyNumber = getKeyNumber(apiKey);
		debug("AI moderation API key #" + keyNumber + " marked failed and cooled down for " + (cooldownMillis / 1000L) + " seconds.");
	}

	public synchronized boolean isCoolingDown(String apiKey) {
		if (apiKey == null || apiKey.isBlank()) {
			return false;
		}

		Long cooldownUntil = cooldownUntilByKey.get(apiKey);
		if (cooldownUntil == null) {
			return false;
		}

		long now = System.currentTimeMillis();
		if (now >= cooldownUntil) {
			cooldownUntilByKey.remove(apiKey);
			return false;
		}

		return true;
	}

	private String selectRoundRobinKey(java.util.Set<String> excludedKeys) {
		int size = apiKeys.size();
		if (size == 0) {
			return null;
		}

		for (int offset = 0; offset < size; offset++) {
			int index = (nextIndex + offset) % size;
			String candidate = apiKeys.get(index);

			if (excludedKeys.contains(candidate)) {
				continue;
			}

			if (isCoolingDown(candidate)) {
				continue;
			}

			nextIndex = (index + 1) % size;

			int keyNumber = index + 1;
			debug("Selected AI moderation API key #" + keyNumber + " using round-robin.");

			return candidate;
		}

		return null;
	}

	private String selectFailoverKey(java.util.Set<String> excludedKeys) {
		for (int i = 0; i < apiKeys.size(); i++) {
			String candidate = apiKeys.get(i);

			if (excludedKeys.contains(candidate)) {
				continue;
			}

			if (isCoolingDown(candidate)) {
				continue;
			}

			int keyNumber = i + 1;
			debug("Selected AI moderation API key #" + keyNumber + " using failover.");

			return candidate;
		}

		return null;
	}

	private List<String> loadConfiguredKeys() {
		List<String> rawKeys = plugin.getConfig().getStringList("ai-moderation.provider.api-keys");
		List<String> normalizedKeys = normalizeKeys(rawKeys);

		if (!normalizedKeys.isEmpty()) {
			return normalizedKeys;
		}

		String singleKey = plugin.getConfig().getString("ai-moderation.provider.api-key", "");
		List<String> fallbackList = new ArrayList<>();
		if (singleKey != null) {
			fallbackList.add(singleKey);
		}

		return normalizeKeys(fallbackList);
	}

	private List<String> normalizeKeys(List<String> rawKeys) {
		List<String> result = new ArrayList<>();
		java.util.Set<String> seen = new HashSet<>();

		if (rawKeys == null) {
			return result;
		}

		for (String rawKey : rawKeys) {
			if (rawKey == null) {
				continue;
			}

			String normalized = rawKey.trim();
			if (normalized.isEmpty()) {
				continue;
			}

			if (seen.contains(normalized)) {
				continue;
			}

			seen.add(normalized);
			result.add(normalized);
		}

		return result;
	}

	private int getKeyNumber(String apiKey) {
		int index = apiKeys.indexOf(apiKey);
		return index >= 0 ? index + 1 : -1;
	}

	private void debug(String message) {
		if (plugin.isDebugSectionEnabled("moderation-key-pool")) {
			plugin.getLogger().info("[Chadchat] " + message);
		}
	}
}