package basementhost.randomchad;

import basementhost.randomchad.command.ChadchatCommand;
import basementhost.randomchad.command.ChadchatTabCompleter;
import basementhost.randomchad.integration.ChadchatPlaceholderExpansion;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.listener.ChatListener;
import basementhost.randomchad.listener.CommandListener;
import basementhost.randomchad.listener.PlayerJoinListener;
import basementhost.randomchad.manager.ChatRateLimiter;
import basementhost.randomchad.manager.HistoryManager;
import basementhost.randomchad.manager.IgnoreManager;
import basementhost.randomchad.manager.ModerationActionHandler;
import basementhost.randomchad.manager.ModerationApiKeyManager;
import basementhost.randomchad.manager.ModerationLogManager;
import basementhost.randomchad.manager.ModerationStrikeManager;
import basementhost.randomchad.manager.MuteDisplayManager;
import basementhost.randomchad.manager.MuteManager;
import basementhost.randomchad.manager.StreamModeManager;
import basementhost.randomchad.manager.TranslationApiKeyManager;
import basementhost.randomchad.manager.TranslationCacheManager;
import basementhost.randomchad.manager.TranslationMessageRegistry;
import basementhost.randomchad.manager.TranslationProfileManager;
import basementhost.randomchad.manager.UntranslatableMessageRegistry;
import basementhost.randomchad.manager.WhitelistManager;
import basementhost.randomchad.manager.WordListManager;
import basementhost.randomchad.model.AutoMuteStage;
import basementhost.randomchad.service.AiModerationService;
import basementhost.randomchad.service.HybridModerationService;
import basementhost.randomchad.service.LocalModerationService;
import basementhost.randomchad.service.ModerationService;
import basementhost.randomchad.service.NoopAiModerationService;
import basementhost.randomchad.service.OpenAiCompatibleModerationService;
import basementhost.randomchad.service.OpenAiCompatibleTranslationService;
import basementhost.randomchad.service.TranslationService;
import basementhost.randomchad.task.MuteRefreshTask;
import basementhost.randomchad.util.ChatTextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class ChadchatPlugin extends JavaPlugin {
	private ChatRateLimiter chatRateLimiter;
	private LanguageManager languageManager;
	private MuteManager muteManager;
	private MuteDisplayManager muteDisplayManager;
	private BukkitTask muteRefreshTask;
	private HistoryManager historyManager;
	private ModerationService moderationService;
	private ModerationLogManager moderationLogManager;
	private ModerationStrikeManager moderationStrikeManager;
	private List<AutoMuteStage> autoMuteStages;
	private WordListManager wordListManager;
	private BukkitTask strikeDecayTask;
	private ModerationActionHandler moderationActionHandler;
	private WhitelistManager whitelistManager;
	private TranslationProfileManager translationProfileManager;
	private TranslationMessageRegistry translationMessageRegistry;
	private TranslationService translationService;
	private TranslationCacheManager translationCacheManager;
	private TranslationApiKeyManager translationApiKeyManager;
	private UntranslatableMessageRegistry untranslatableMessageRegistry;
	private ModerationApiKeyManager moderationApiKeyManager;
	private IgnoreManager ignoreManager;
	private StreamModeManager streamModeManager;

	@Override
	public void onEnable() {
		getLogger().info("[Chadchat] Loaded！");
		saveDefaultConfig();

		languageManager = new LanguageManager(this);
		languageManager.loadLanguage();
		autoMuteStages = loadAutoMuteStages();

		chatRateLimiter = new ChatRateLimiter(this);

		muteManager = new MuteManager(this);
		muteDisplayManager = new MuteDisplayManager(this);
		historyManager = new HistoryManager(this);
		moderationActionHandler = new ModerationActionHandler(this);
		moderationLogManager = new ModerationLogManager(this);
		moderationApiKeyManager = new ModerationApiKeyManager(this);
		wordListManager = new WordListManager(this);
		wordListManager.load();
		whitelistManager = new WhitelistManager(this);
		whitelistManager.load();
		ignoreManager = new IgnoreManager(this);
		ignoreManager.load();
		streamModeManager = new StreamModeManager();

		initializeTranslationComponents();
		initializeModerationComponents();

		moderationStrikeManager = new ModerationStrikeManager();

		getServer().getPluginManager().registerEvents(new ChatListener(this), this);
		getServer().getPluginManager().registerEvents(new CommandListener(this), this);
		getServer().getPluginManager().registerEvents(new PlayerJoinListener(this), this);
		startStrikeDecayTask();

		if (getCommand("chadchat") != null) {
			getCommand("chadchat").setExecutor(new ChadchatCommand(this));
			getCommand("chadchat").setTabCompleter(new ChadchatTabCompleter(this));
		}

		if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
			new ChadchatPlaceholderExpansion(this).register();
			getLogger().info("[Chadchat] PlaceholderAPI hooked successfully。");
		}

		muteDisplayManager.refreshAllOnlinePlayers();
		restartMuteRefreshTask();
		getLogger().info("[Chadchat] Plugin enabled！");
	}

	@Override
	public void onDisable() {
		if (ignoreManager != null) {
			ignoreManager.save();
		}
		if (untranslatableMessageRegistry != null) {
			untranslatableMessageRegistry.clear();
		}
		if (muteRefreshTask != null) {
			muteRefreshTask.cancel();
		}
		if (strikeDecayTask != null) {
			strikeDecayTask.cancel();
		}
		getLogger().info("[Chadchat] Plugin Disabled！");
	}

	private void initializeTranslationComponents() {
		translationProfileManager = new TranslationProfileManager(this);
		translationMessageRegistry = new TranslationMessageRegistry(this);
		translationCacheManager = new TranslationCacheManager(this);
		translationApiKeyManager = new TranslationApiKeyManager(this);
		untranslatableMessageRegistry = new UntranslatableMessageRegistry();
		translationService = createTranslationService();
	}

	public void reloadTranslationComponents() {
		initializeTranslationComponents();
		getLogger().info("[Chadchat] Translation components reloaded.");
	}

	private TranslationService createTranslationService() {
		String providerName = getConfig().getString("translation.provider.name", "openai-compatible");
		String normalized = normalizeProviderName(providerName);

		switch (normalized) {
			case "openai-compatible":
			case "openai":
			case "chat-completions":
				getLogger().info("[Chadchat] Using translation provider: " + providerName);
				return new OpenAiCompatibleTranslationService(this);
			default:
				getLogger().warning("[Chadchat] Unknown translation provider '" + providerName
						+ "', falling back to openai-compatible.");
				return new OpenAiCompatibleTranslationService(this);
		}
	}

	private void initializeModerationComponents() {
		moderationApiKeyManager = new ModerationApiKeyManager(this);
		LocalModerationService localModerationService = new LocalModerationService(this);
		AiModerationService aiModerationService = createAiModerationService();
		moderationService = new HybridModerationService(this, localModerationService, aiModerationService);
	}

	public void reloadModerationComponents() {
		initializeModerationComponents();
		getLogger().info("[Chadchat] Moderation components reloaded.");
	}

	private AiModerationService createAiModerationService() {
		if (!getConfig().getBoolean("ai-moderation.enabled", false)) {
			getLogger().info("[Chadchat] AI moderation disabled. Using NoopAiModerationService.");
			return new NoopAiModerationService();
		}

		String providerName = getConfig().getString("ai-moderation.provider.name", "openai-compatible");
		String normalized = normalizeProviderName(providerName);

		switch (normalized) {
			case "openai-compatible":
			case "openai":
			case "chat-completions":
				getLogger().info("[Chadchat] Using AI moderation provider: " + providerName);
				return new OpenAiCompatibleModerationService(this);
			default:
				getLogger().warning("[Chadchat] Unknown AI moderation provider '" + providerName
						+ "', falling back to openai-compatible.");
				return new OpenAiCompatibleModerationService(this);
		}
	}

	private String normalizeProviderName(String providerName) {
		if (providerName == null || providerName.isBlank()) {
			return "openai-compatible";
		}
		return providerName.trim().toLowerCase(Locale.ROOT);
	}

	public ChatRateLimiter getChatRateLimiter() {
		return chatRateLimiter;
	}

	public LanguageManager getLanguageManager() {
		return languageManager;
	}

	public MuteManager getMuteManager() {
		return muteManager;
	}

	public MuteDisplayManager getMuteDisplayManager() {
		return muteDisplayManager;
	}

	public HistoryManager getHistoryManager() {
		return historyManager;
	}

	public ModerationService getModerationService() {
		return moderationService;
	}

	public ModerationLogManager getModerationLogManager() {
		return moderationLogManager;
	}

	public ModerationStrikeManager getModerationStrikeManager() {
		return moderationStrikeManager;
	}

	public List<AutoMuteStage> getAutoMuteStages() {
		return autoMuteStages;
	}

	public WordListManager getWordListManager() {
		return wordListManager;
	}

	public TranslationProfileManager getTranslationProfileManager() {
		return translationProfileManager;
	}

	public void reloadModerationSettings() {
		autoMuteStages = loadAutoMuteStages();
		restartStrikeDecayTask();
	}

	public ModerationActionHandler getModerationActionHandler() {
		return moderationActionHandler;
	}

	public WhitelistManager getWhitelistManager() {
		return whitelistManager;
	}

	public TranslationMessageRegistry getTranslationMessageRegistry() {
		return translationMessageRegistry;
	}

	public TranslationService getTranslationService() {
		return translationService;
	}

	public TranslationCacheManager getTranslationCacheManager() {
		return translationCacheManager;
	}

	public TranslationApiKeyManager getTranslationApiKeyManager() {
		return translationApiKeyManager;
	}

	public UntranslatableMessageRegistry getUntranslatableMessageRegistry() {
		return untranslatableMessageRegistry;
	}

	public ModerationApiKeyManager getModerationApiKeyManager() {
		return moderationApiKeyManager;
	}

	public IgnoreManager getIgnoreManager() {
		return ignoreManager;
	}

	public String getChatPrefixPlaceholder() {
		return getConfig().getString("chat.prefix-placeholder", "%vault_prefix%");
	}

	public String getChatSuffixPlaceholder() {
		return getConfig().getString("chat.suffix-placeholder", "%luckperms_suffix%");
	}

	public String getChatFormat() {
		return getConfig().getString("chat.format", "{translate_button} {player_name}: {message}");
	}

	public boolean isChatDisplayEnabled() {
		return getConfig().getBoolean("chat.enabled", true);
	}

	public StreamModeManager getStreamModeManager() {
		return streamModeManager;
	}

	public boolean isDebugEnabled() {
		return getConfig().getBoolean("debug.enabled", false);
	}

	public boolean isDebugSectionEnabled(String key) {
		if (!isDebugEnabled()) {
			return false;
		}
		return getConfig().getBoolean("debug." + key, false);
	}

	public void restartMuteRefreshTask() {
		if (muteRefreshTask != null) {
			muteRefreshTask.cancel();
		}
		int intervalSeconds = Math.max(1, getConfig().getInt("mute.refresh-interval-seconds", 5));
		long intervalTicks = intervalSeconds * 20L;
		muteRefreshTask = new MuteRefreshTask(this).runTaskTimer(this, intervalTicks, intervalTicks);
	}

	private List<AutoMuteStage> loadAutoMuteStages() {
		List<AutoMuteStage> stages = new ArrayList<>();
		List<?> rawList = getConfig().getList("moderation.auto-mute.stages");
		if (rawList == null) {
			return stages;
		}

		for (Object obj : rawList) {
			if (!(obj instanceof java.util.Map<?, ?> map)) {
				continue;
			}

			Object thresholdObj = map.get("threshold");
			Object durationObj = map.get("duration-seconds");
			Object reasonObj = map.get("reason");

			if (!(thresholdObj instanceof Number) || !(durationObj instanceof Number)) {
				continue;
			}

			int threshold = ((Number) thresholdObj).intValue();
			long durationSeconds = ((Number) durationObj).longValue();
			String reason = reasonObj == null ? "" : reasonObj.toString();
			if (reason.isBlank() || reason.equals("Auto mute: reached " + threshold + " moderation strikes")) {
				reason = languageManager.getMessage("messages.auto-mute-reason", "{strikes}", String.valueOf(threshold));
			}

			stages.add(new AutoMuteStage(threshold, durationSeconds, reason));
		}

		stages.sort(Comparator.comparingInt(AutoMuteStage::getThreshold));
		return stages;
	}

	public AutoMuteStage findMatchingAutoMuteStage(int strikeCount) {
		AutoMuteStage matched = null;
		for (AutoMuteStage stage : autoMuteStages) {
			if (strikeCount >= stage.getThreshold()) {
				matched = stage;
			}
		}
		return matched;
	}

	public String getChatFormatForPlayer(Player player) {
		if (!getConfig().getBoolean("chat.group-formats.enabled", false)) {
			return getChatFormat();
		}

		List<?> formatList = getConfig().getList("chat.group-formats.formats");
		if (formatList == null) {
			return getChatFormat();
		}

		for (Object entry : formatList) {
			if (!(entry instanceof java.util.Map<?, ?> map)) {
				continue;
			}

			Object permissionObj = map.get("permission");
			Object formatObj = map.get("format");

			if (!(permissionObj instanceof String permission) || !(formatObj instanceof String format)) {
				continue;
			}

			if (player.hasPermission(permission)) {
				return format;
			}
		}

		return getChatFormat();
	}

	public String getPlayerSuffixForChat(Player player) {
		String placeholder = getChatSuffixPlaceholder();

		if (placeholder == null || placeholder.isEmpty()) {
			return "";
		}

		if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
			return "";
		}

		return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, placeholder);
	}

	private void startStrikeDecayTask() {
		if (!getConfig().getBoolean("moderation.strike-decay.enabled", false)) {
			getLogger().info("Strike decay is disabled.");
			return;
		}

		int intervalSeconds = getConfig().getInt("moderation.strike-decay.interval-seconds", 180);
		int amount = getConfig().getInt("moderation.strike-decay.amount", 1);

		if (intervalSeconds <= 0 || amount <= 0) {
			getLogger().warning("Invalid strike decay configuration. Task not started.");
			return;
		}

		long intervalTicks = intervalSeconds * 20L;

		strikeDecayTask = getServer().getScheduler().runTaskTimer(this, () -> {
			for (org.bukkit.entity.Player onlinePlayer : getServer().getOnlinePlayers()) {
				int before = moderationStrikeManager.getStrikes(onlinePlayer.getUniqueId());
				int after = moderationStrikeManager.reduceStrikes(onlinePlayer.getUniqueId(), amount);

				if (before != after && isDebugSectionEnabled("strike-decay")) {
					getLogger().info(
							"Strike decay for " + onlinePlayer.getName()
									+ ": " + before + " -> " + after
					);
				}
			}
		}, intervalTicks, intervalTicks);

		getLogger().info("Strike decay task started: every " + intervalSeconds + " seconds, reduce by " + amount + ".");
	}

	public String getPlayerPrefixForChat(Player player) {
		String placeholder = getChatPrefixPlaceholder();

		if (placeholder == null || placeholder.isEmpty()) {
			return "";
		}

		if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
			return "";
		}

		return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, placeholder);
	}

	public Component getDisplayNameForChat(Player player) {
		Component displayName = player.displayName();
		if (displayName != null) {
			return ChatTextUtil.parseColors(displayName);
		}
		return Component.text(player.getName(), NamedTextColor.YELLOW);
	}

	public void restartStrikeDecayTask() {
		if (strikeDecayTask != null) {
			strikeDecayTask.cancel();
			strikeDecayTask = null;
		}
		startStrikeDecayTask();
	}
}
