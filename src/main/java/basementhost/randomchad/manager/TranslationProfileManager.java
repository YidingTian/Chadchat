package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.TranslationProfile;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class TranslationProfileManager {

	private final ChadchatPlugin plugin;
	private final File profilesFolder;

	public TranslationProfileManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		this.profilesFolder = new File(plugin.getDataFolder(), "translation-profiles");
		createProfilesFolder();
	}

	public TranslationProfile loadOrCreateProfile(UUID uuid) {
		File file = getProfileFile(uuid);

		if (!file.exists()) {
			TranslationProfile profile = createDefaultProfile(uuid);
			applyInitialQuotaIfNeeded(profile);
			saveProfile(profile);
			return profile;
		}

		FileConfiguration config = YamlConfiguration.loadConfiguration(file);

		String uuidString = config.getString("uuid", uuid.toString());
		String targetLanguage = config.getString("target-language", getDefaultLanguage());

		int remainingQuota;
		if (config.contains("remaining-quota")) {
			remainingQuota = Math.max(0, config.getInt("remaining-quota", 0));
		} else {
			remainingQuota = getFirstJoinAmount();
		}

		boolean receivedInitialQuota;
		if (config.contains("received-initial-quota")) {
			receivedInitialQuota = config.getBoolean("received-initial-quota", false);
		} else {
			receivedInitialQuota = true;
		}

		long lastRefillTimestamp;
		if (config.contains("last-refill-timestamp")) {
			lastRefillTimestamp = Math.max(0L, config.getLong("last-refill-timestamp", System.currentTimeMillis()));
		} else {
			lastRefillTimestamp = System.currentTimeMillis();
		}

		UUID profileUuid;
		try {
			profileUuid = UUID.fromString(uuidString);
		} catch (IllegalArgumentException e) {
			profileUuid = uuid;
			plugin.getLogger().warning("Invalid UUID in translation profile " + file.getName() + ", falling back to requested UUID.");
		}

		TranslationProfile profile = new TranslationProfile(
				profileUuid,
				targetLanguage,
				remainingQuota,
				receivedInitialQuota,
				lastRefillTimestamp
		);

		applyInitialQuotaIfNeeded(profile);
		saveProfile(profile);
		return profile;
	}

	public void saveProfile(TranslationProfile profile) {
		if (profile == null) {
			return;
		}

		File file = getProfileFile(profile.getUuid());
		FileConfiguration config = new YamlConfiguration();

		config.set("uuid", profile.getUuid().toString());
		config.set("target-language", profile.getTargetLanguage());
		config.set("remaining-quota", profile.getRemainingQuota());
		config.set("received-initial-quota", profile.hasReceivedInitialQuota());
		config.set("last-refill-timestamp", profile.getLastRefillTimestamp());

		try {
			config.save(file);
		} catch (IOException e) {
			plugin.getLogger().warning("Failed to save translation profile for " + profile.getUuid() + ": " + e.getMessage());
		}
	}

	public boolean isSupportedLanguage(String languageCode) {
		if (languageCode == null || languageCode.isBlank()) {
			return false;
		}

		List<String> supportedLanguages = plugin.getConfig().getStringList("translation.supported-languages");
		Set<String> normalized = new HashSet<>();
		for (String language : supportedLanguages) {
			if (language != null && !language.isBlank()) {
				normalized.add(language.trim().toLowerCase());
			}
		}

		return normalized.contains(languageCode.trim().toLowerCase());
	}

	public String getDefaultLanguage() {
		return plugin.getConfig().getString("translation.default-language", "en");
	}

	public List<String> getSupportedLanguages() {
		return plugin.getConfig().getStringList("translation.supported-languages");
	}

	public String findSupportedLanguageCode(String languageCode) {
		if (languageCode == null || languageCode.isBlank()) {
			return null;
		}

		List<String> supportedLanguages = plugin.getConfig().getStringList("translation.supported-languages");
		for (String language : supportedLanguages) {
			if (language != null && language.equalsIgnoreCase(languageCode.trim())) {
				return language;
			}
		}
		return null;
	}

	public boolean applyInitialQuotaIfNeeded(TranslationProfile profile) {
		if (profile == null) {
			return false;
		}

		if (profile.hasReceivedInitialQuota()) {
			return false;
		}

		if (!isQuotaSystemEnabled()) {
			profile.setReceivedInitialQuota(true);
			profile.setLastRefillTimestamp(System.currentTimeMillis());
			return true;
		}

		if (!isFirstJoinEnabled()) {
			profile.setReceivedInitialQuota(true);
			profile.setLastRefillTimestamp(System.currentTimeMillis());
			return true;
		}

		int initialAmount = Math.max(0, getFirstJoinAmount());
		profile.setRemainingQuota(profile.getRemainingQuota() + initialAmount);
		profile.setReceivedInitialQuota(true);

		if (profile.getLastRefillTimestamp() <= 0L) {
			profile.setLastRefillTimestamp(System.currentTimeMillis());
		}

		return true;
	}

	public boolean refillQuotaIfNeeded(Player player) {
		if (player == null) {
			return false;
		}

		TranslationProfile profile = loadOrCreateProfile(player.getUniqueId());
		boolean changed = refillQuotaIfNeeded(player, profile);

		if (changed) {
			saveProfile(profile);
		}

		return changed;
	}

	public boolean refillQuotaIfNeeded(Player player, TranslationProfile profile) {
		if (player == null || profile == null) {
			return false;
		}

		if (!isQuotaSystemEnabled()) {
			return false;
		}

		QuotaGroup matchedGroup = getHighestPriorityGroup(player);
		if (matchedGroup == null) {
			return false;
		}

		int maxQuota = Math.max(0, matchedGroup.getMaxQuota());
		int currentQuota = Math.max(0, profile.getRemainingQuota());

		if (currentQuota >= maxQuota) {
			if (profile.getLastRefillTimestamp() <= 0L) {
				profile.setLastRefillTimestamp(System.currentTimeMillis());
				return true;
			}
			return false;
		}

		long now = System.currentTimeMillis();
		long lastRefill = profile.getLastRefillTimestamp();

		if (lastRefill <= 0L) {
			profile.setLastRefillTimestamp(now);
			return true;
		}

		long intervalMillis = Math.max(1L, matchedGroup.getRefillIntervalSeconds()) * 1000L;
		long elapsed = now - lastRefill;

		if (elapsed < intervalMillis) {
			return false;
		}

		long cycles = elapsed / intervalMillis;
		if (cycles <= 0L) {
			return false;
		}

		long totalToAddLong = cycles * (long) Math.max(0, matchedGroup.getRefillAmount());
		int totalToAdd;
		if (totalToAddLong > Integer.MAX_VALUE) {
			totalToAdd = Integer.MAX_VALUE;
		} else {
			totalToAdd = (int) totalToAddLong;
		}

		int newQuota = Math.min(maxQuota, currentQuota + totalToAdd);
		if (newQuota == currentQuota) {
			profile.setLastRefillTimestamp(lastRefill + (cycles * intervalMillis));
			return true;
		}

		profile.setRemainingQuota(newQuota);
		profile.setLastRefillTimestamp(lastRefill + (cycles * intervalMillis));
		return true;
	}

	public QuotaGroup getHighestPriorityGroup(Player player) {
		if (player == null) {
			return null;
		}

		ConfigurationSection groupsSection = plugin.getConfig().getConfigurationSection("translation.quota.groups");
		if (groupsSection == null) {
			return null;
		}

		return groupsSection.getKeys(false).stream()
				.map(key -> readQuotaGroup(groupsSection, key))
				.filter(group -> group != null && group.getPermission() != null && !group.getPermission().isBlank())
				.filter(group -> player.hasPermission(group.getPermission()))
				.max(Comparator.comparingInt(QuotaGroup::getPriority))
				.orElse(null);
	}

	public int getCurrentMaxQuota(Player player) {
		QuotaGroup group = getHighestPriorityGroup(player);
		if (group == null) {
			return 0;
		}
		return Math.max(0, group.getMaxQuota());
	}

	public boolean addQuota(UUID uuid, int amount) {
		if (uuid == null || amount < 0) {
			return false;
		}

		TranslationProfile profile = loadOrCreateProfile(uuid);
		profile.setRemainingQuota(profile.getRemainingQuota() + amount);
		saveProfile(profile);
		return true;
	}

	public boolean reduceQuota(UUID uuid, int amount) {
		if (uuid == null || amount < 0) {
			return false;
		}

		TranslationProfile profile = loadOrCreateProfile(uuid);
		profile.setRemainingQuota(Math.max(0, profile.getRemainingQuota() - amount));
		saveProfile(profile);
		return true;
	}

	public boolean setQuota(UUID uuid, int amount) {
		if (uuid == null || amount < 0) {
			return false;
		}

		TranslationProfile profile = loadOrCreateProfile(uuid);
		profile.setRemainingQuota(amount);
		saveProfile(profile);
		return true;
	}

	private TranslationProfile createDefaultProfile(UUID uuid) {
		long now = System.currentTimeMillis();
		return new TranslationProfile(
				uuid,
				getDefaultLanguage(),
				0,
				false,
				now
		);
	}

	private File getProfileFile(UUID uuid) {
		return new File(profilesFolder, uuid.toString() + ".yml");
	}

	private void createProfilesFolder() {
		if (!profilesFolder.exists()) {
			profilesFolder.mkdirs();
		}
	}

	private boolean isQuotaSystemEnabled() {
		return plugin.getConfig().getBoolean("translation.quota.enabled", true);
	}

	private boolean isFirstJoinEnabled() {
		return plugin.getConfig().getBoolean("translation.quota.first-join.enabled", true);
	}

	private int getFirstJoinAmount() {
		return Math.max(0, plugin.getConfig().getInt("translation.quota.first-join.amount", 20));
	}

	private QuotaGroup readQuotaGroup(ConfigurationSection groupsSection, String key) {
		if (groupsSection == null || key == null || key.isBlank()) {
			return null;
		}

		ConfigurationSection section = groupsSection.getConfigurationSection(key);
		if (section == null) {
			return null;
		}

		String permission = section.getString("permission", "");
		int priority = section.getInt("priority", 0);
		int refillAmount = Math.max(0, section.getInt("refill-amount", 0));
		int refillIntervalSeconds = Math.max(1, section.getInt("refill-interval-seconds", 1800));
		int maxQuota = Math.max(0, section.getInt("max-quota", 0));

		return new QuotaGroup(
				key,
				permission,
				priority,
				refillAmount,
				refillIntervalSeconds,
				maxQuota
		);
	}

	public static class QuotaGroup {
		private final String key;
		private final String permission;
		private final int priority;
		private final int refillAmount;
		private final int refillIntervalSeconds;
		private final int maxQuota;

		public QuotaGroup(String key, String permission, int priority, int refillAmount, int refillIntervalSeconds, int maxQuota) {
			this.key = key;
			this.permission = permission;
			this.priority = priority;
			this.refillAmount = refillAmount;
			this.refillIntervalSeconds = refillIntervalSeconds;
			this.maxQuota = maxQuota;
		}

		public String getKey() {
			return key;
		}

		public String getPermission() {
			return permission;
		}

		public int getPriority() {
			return priority;
		}

		public int getRefillAmount() {
			return refillAmount;
		}

		public int getRefillIntervalSeconds() {
			return refillIntervalSeconds;
		}

		public int getMaxQuota() {
			return maxQuota;
		}
	}
}