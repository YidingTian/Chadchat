package basementhost.randomchad.translation;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
			saveProfile(profile);
			return profile;
		}

		FileConfiguration config = YamlConfiguration.loadConfiguration(file);

		String uuidString = config.getString("uuid", uuid.toString());
		String targetLanguage = config.getString("target-language", getDefaultLanguage());
		int remainingQuota = config.getInt("remaining-quota", getDailyQuotaAmount());
		String lastResetDate = config.getString("last-reset-date", getCurrentQuotaDateString());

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
				lastResetDate
		);

		if (resetQuotaIfNeeded(profile)) {
			saveProfile(profile);
		}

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
		config.set("last-reset-date", profile.getLastResetDate());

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

	public boolean resetQuotaIfNeeded(TranslationProfile profile) {
		if (profile == null) {
			return false;
		}

		String currentQuotaDate = getCurrentQuotaDateString();
		String lastResetDate = profile.getLastResetDate();

		if (lastResetDate == null || !lastResetDate.equals(currentQuotaDate)) {
			profile.setRemainingQuota(getDailyQuotaAmount());
			profile.setLastResetDate(currentQuotaDate);
			return true;
		}

		return false;
	}

	public String getDefaultLanguage() {
		return plugin.getConfig().getString("translation.default-language", "en");
	}

	public int getDailyQuotaAmount() {
		return plugin.getConfig().getInt("translation.daily-quota.amount", 200);
	}

	public List<String> getSupportedLanguages() {
		return plugin.getConfig().getStringList("translation.supported-languages");
	}

	private TranslationProfile createDefaultProfile(UUID uuid) {
		return new TranslationProfile(
				uuid,
				getDefaultLanguage(),
				getDailyQuotaAmount(),
				getCurrentQuotaDateString()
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

	private String getCurrentQuotaDateString() {
		ZoneId zoneId = getQuotaZoneId();
		LocalTime resetTime = getQuotaResetTime();
		ZonedDateTime now = ZonedDateTime.now(zoneId);

		LocalDate quotaDate = now.toLocalDate();
		if (now.toLocalTime().isBefore(resetTime)) {
			quotaDate = quotaDate.minusDays(1);
		}

		return quotaDate.toString();
	}

	private ZoneId getQuotaZoneId() {
		String timezone = plugin.getConfig().getString("translation.daily-quota.timezone", "UTC");

		try {
			return ZoneId.of(timezone);
		} catch (Exception e) {
			plugin.getLogger().warning("Invalid translation.daily-quota.timezone: " + timezone + ", falling back to UTC.");
			return ZoneId.of("UTC");
		}
	}

	private LocalTime getQuotaResetTime() {
		String resetTimeText = plugin.getConfig().getString("translation.daily-quota.reset-time", "00:00");

		try {
			return LocalTime.parse(resetTimeText);
		} catch (Exception e) {
			plugin.getLogger().warning("Invalid translation.daily-quota.reset-time: " + resetTimeText + ", falling back to 00:00.");
			return LocalTime.MIDNIGHT;
		}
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
}