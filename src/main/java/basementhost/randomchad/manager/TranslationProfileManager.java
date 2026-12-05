package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.TranslationProfile;
import basementhost.randomchad.storage.TranslationProfileStore;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class TranslationProfileManager {

	private final ChadchatPlugin plugin;
	private final File profilesFolder;

	private final TranslationProfileStore store;
	private final boolean sharedRequired;
	private final ThreadPoolExecutor worker;

	public TranslationProfileManager(ChadchatPlugin plugin, TranslationProfileStore store, boolean sharedRequired) {
		this.plugin = plugin;
		this.profilesFolder = new File(plugin.getDataFolder(), "translation-profiles");
		this.store = store;
		this.sharedRequired = sharedRequired;
		this.worker = store == null ? null : new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(128), task -> {
					Thread thread = new Thread(task, "ChadChat-translation-storage");
					thread.setDaemon(true);
					return thread;
				});
		createProfilesFolder();
	}

	public <T> void edit(UUID uuid, Player player, Function<TranslationProfile, T> operation,
						 Consumer<T> complete, Runnable failed) {
		QuotaGroup refillGroup = isQuotaSystemEnabled() ? getHighestPriorityGroup(player) : null;
		Function<TranslationProfile, T> mutation = profile -> {
			applyInitialQuotaIfNeeded(profile);
			refillQuotaIfNeeded(refillGroup, profile);
			return operation.apply(profile);
		};
		if (store == null) {
			if (sharedRequired) {
				failed.run();
				return;
			}
			T result;
			try {
				TranslationProfile profile = readLegacyProfile(uuid);
				result = mutation.apply(profile);
				saveLocalProfile(profile);
			} catch (IOException | IllegalStateException e) {
				failed.run();
				return;
			}
			complete.accept(result);
			return;
		}
		try {
			worker.execute(() -> {
				try {
					T result = store.edit(uuid, () -> readLegacyProfile(uuid), mutation);
					onMain(() -> complete.accept(result));
				} catch (SQLException | IllegalStateException e) {
					onMain(failed);
				}
			});
		} catch (RejectedExecutionException e) {
			failed.run();
		}
	}

	private void onMain(Runnable task) {
		if (plugin.isEnabled() && !worker.isShutdown()) {
			plugin.getServer().getScheduler().runTask(plugin, task);
		}
	}

	public void importLegacy() {
		if (worker == null) {
			return;
		}
		worker.execute(() -> {
			File[] files = profilesFolder.listFiles(file -> file.isFile() && file.getName().endsWith(".yml"));
			if (files == null) {
				return;
			}
			int failures = 0;
			for (File file : files) {
				if (worker.isShutdown()) {
					return;
				}
				try {
					String filename = file.getName();
					UUID uuid = UUID.fromString(filename.substring(0, filename.length() - 4));
					store.edit(uuid, () -> readLegacyProfile(uuid), profile -> null);
				} catch (IllegalArgumentException | IllegalStateException e) {
					failures++;
				} catch (SQLException e) {
					plugin.getLogger().warning("ChadChat translation profile import paused after a database error. Restart to retry.");
					return;
				}
			}
			plugin.getLogger().info("ChadChat legacy translation profiles checked. Invalid files: " + failures + ".");
		});
	}

	public void close() {
		if (worker != null) {
			worker.shutdownNow();
		}
	}

	private TranslationProfile readLegacyProfile(UUID uuid) {
		File file = getProfileFile(uuid);
		if (!file.isFile()) {
			return createDefaultProfile(uuid);
		}

		YamlConfiguration config = new YamlConfiguration();
		try {
			config.load(file);
		} catch (IOException | InvalidConfigurationException e) {
			throw new IllegalStateException("Could not read translation profile", e);
		}
		String language = config.getString("target-language", getDefaultLanguage());
		int quota = Math.max(0, config.getInt("remaining-quota", getFirstJoinAmount()));
		boolean initialized = config.getBoolean("received-initial-quota", true);
		long refill = Math.max(0L, config.getLong("last-refill-timestamp", System.currentTimeMillis()));
		return new TranslationProfile(uuid, language, quota, initialized, refill);
	}

	private void saveLocalProfile(TranslationProfile profile) throws IOException {
		YamlConfiguration config = new YamlConfiguration();
		config.set("uuid", profile.getUuid().toString());
		config.set("target-language", profile.getTargetLanguage());
		config.set("remaining-quota", profile.getRemainingQuota());
		config.set("received-initial-quota", profile.hasReceivedInitialQuota());
		config.set("last-refill-timestamp", profile.getLastRefillTimestamp());
		config.save(getProfileFile(profile.getUuid()));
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
		profile.setRemainingQuota((int) Math.min(Integer.MAX_VALUE, (long) profile.getRemainingQuota() + initialAmount));
		profile.setReceivedInitialQuota(true);

		if (profile.getLastRefillTimestamp() <= 0L) {
			profile.setLastRefillTimestamp(System.currentTimeMillis());
		}

		return true;
	}

	private boolean refillQuotaIfNeeded(QuotaGroup matchedGroup, TranslationProfile profile) {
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

		long refillAmount = Math.max(0, matchedGroup.getRefillAmount());
		long needed = maxQuota - currentQuota;
		long increase = Math.min(cycles, needed) * refillAmount;
		int newQuota = (int) Math.min(maxQuota, currentQuota + increase);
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