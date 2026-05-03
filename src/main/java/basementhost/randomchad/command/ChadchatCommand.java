package basementhost.randomchad.command;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.TimeUtil;
import basementhost.randomchad.moderation.LanguageManager;
import basementhost.randomchad.translation.TranslatableMessage;
import basementhost.randomchad.translation.TranslationProfile;
import basementhost.randomchad.translation.TranslationProfileManager;
import basementhost.randomchad.translation.TranslationResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Handle commands
public class ChadchatCommand implements CommandExecutor {
	private final ChadchatPlugin plugin;

	public ChadchatCommand(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		LanguageManager lang = plugin.getLanguageManager();
		String operatorName = (sender instanceof Player) ? sender.getName() : "CONSOLE";

		if (args.length == 0) {
			sender.sendMessage(Component.text(lang.getMessage("command.usage")));
			return true;
		}

		if (args[0].equalsIgnoreCase("translate")) {
			return handleTranslateCommand(sender, args, lang);
		}

		if (args[0].equalsIgnoreCase("quota")) {
			return handleQuotaAdminCommand(sender, args, lang);
		}

		if (args[0].equalsIgnoreCase("stream")) {
			return handleStreamCommand(sender, lang);
		}

		if (isIgnoreSubcommand(args[0])) {
			return handleIgnoreCommand(sender, args, lang);
		}

		if (!sender.hasPermission("chadchat.admin")) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		if (args[0].equalsIgnoreCase("reload")) {
			plugin.reloadConfig();
			plugin.getLanguageManager().loadLanguage();
			plugin.getMuteManager().reloadMuteFile();
			plugin.getHistoryManager().reloadHistoryFile();
			plugin.getWordListManager().load();
			plugin.reloadModerationSettings();
			plugin.reloadTranslationComponents();
			plugin.reloadModerationComponents();
			plugin.getMuteDisplayManager().refreshAllOnlinePlayers();
			plugin.restartMuteRefreshTask();
			plugin.getWhitelistManager().reload();
			plugin.getIgnoreManager().reload();
			sender.sendMessage(Component.text(plugin.getLanguageManager().getMessage("command.reload-success")));
			return true;
		}

		if (args[0].equalsIgnoreCase("mute")) {
			if (args.length < 3) {
				sender.sendMessage(Component.text(lang.getMessage("command.mute-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			String durationInput = args[2];
			long durationMillis = TimeUtil.parseDurationToMillis(durationInput);
			if (durationMillis == -2) {
				sender.sendMessage(Component.text(lang.getMessage("command.invalid-duration")));
				return true;
			}
			String reason = "";
			if (args.length >= 4) {
				StringBuilder reasonBuilder = new StringBuilder();
				for (int i = 3; i < args.length; i++) {
					reasonBuilder.append(args[i]);
					if (i < args.length - 1) {
						reasonBuilder.append(" ");
					}
				}
				reason = reasonBuilder.toString();
			}
			if (durationMillis == -1) {
				plugin.getMuteManager().mutePlayer(targetUuid, targetName, -1, reason, operatorName);
				plugin.getHistoryManager().addHistory(
						"mute",
						targetName,
						targetUuid,
						"permanent",
						reason,
						operatorName
				);
				if (target.isOnline() && target.getPlayer() != null) {
					plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
				}
				String displayReason = reason.isEmpty() ? "-" : reason;
				sender.sendMessage(Component.text(
						lang.getMessage("command.mute-success-permanent", Map.of(
								"{player}", targetName,
								"{reason}", displayReason
						))
				));
				return true;
			}
			long mutedUntil = System.currentTimeMillis() + durationMillis;
			plugin.getMuteManager().mutePlayer(targetUuid, targetName, mutedUntil, reason, operatorName);
			plugin.getHistoryManager().addHistory(
					"mute",
					targetName,
					targetUuid,
					durationInput,
					reason,
					operatorName
			);
			if (target.isOnline() && target.getPlayer() != null) {
				plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
			}
			String displayReason = reason.isEmpty() ? "-" : reason;
			sender.sendMessage(Component.text(
					lang.getMessage("command.mute-success-temp", Map.of(
							"{player}", targetName,
							"{time}", durationInput,
							"{reason}", displayReason
					))
			));
			return true;
		}

		if (args[0].equalsIgnoreCase("unmute")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.unmute-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			if (!plugin.getMuteManager().hasMuteRecord(targetUuid) || !plugin.getMuteManager().isMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-muted")));
				return true;
			}
			plugin.getMuteManager().unmutePlayer(targetUuid);
			plugin.getHistoryManager().addHistory(
					"unmute",
					targetName,
					targetUuid,
					"",
					"",
					operatorName
			);
			if (target.isOnline() && target.getPlayer() != null) {
				plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
			}
			sender.sendMessage(Component.text(
					lang.getMessage("command.unmute-success", Map.of(
							"{player}", targetName
					))
			));
			return true;
		}

		if (args[0].equalsIgnoreCase("status")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			sender.sendMessage(Component.text(lang.getMessage("command.status-header")));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-player", Map.of(
							"{player}", targetName
					))
			));
			if (!plugin.getMuteManager().isMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-state-not-muted")));
				return true;
			}
			String reason = plugin.getMuteManager().getReason(targetUuid);
			String displayReason = (reason == null || reason.isEmpty()) ? "-" : reason;
			String operator = plugin.getMuteManager().getOperator(targetUuid);
			String displayOperator = (operator == null || operator.isEmpty()) ? "-" : operator;
			if (plugin.getMuteManager().isPermanentlyMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-state-permanent")));
				sender.sendMessage(Component.text(
						lang.getMessage("command.status-reason", Map.of(
								"{reason}", displayReason
						))
				));
				sender.sendMessage(Component.text(
						lang.getMessage("command.status-operator", Map.of(
								"{operator}", displayOperator
						))
				));
				return true;
			}
			String remainingTime = TimeUtil.formatRemainingTime(
					plugin.getMuteManager().getRemainingMuteMillis(targetUuid)
			);
			sender.sendMessage(Component.text(lang.getMessage("command.status-state-temp")));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-remaining", Map.of(
							"{time}", remainingTime
					))
			));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-reason", Map.of(
							"{reason}", displayReason
					))
			));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-operator", Map.of(
							"{operator}", displayOperator
					))
			));
			return true;
		}

		if (args[0].equalsIgnoreCase("history")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.history-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			String targetName = target.getName() != null ? target.getName() : args[1];
			sender.sendMessage(Component.text(lang.getMessage("command.history-header")));
			sender.sendMessage(Component.text(
					lang.getMessage("command.history-player", Map.of(
							"{player}", targetName
					))
			));
			List<Map<String, Object>> historyList =
					plugin.getHistoryManager().getHistoryByPlayerName(targetName);
			if (historyList.isEmpty()) {
				sender.sendMessage(Component.text(lang.getMessage("command.history-empty")));
				return true;
			}
			int total = historyList.size();
			int startIndex = Math.max(0, total - 10);
			int displayIndex = 1;
			for (int i = startIndex; i < total; i++) {
				Map<String, Object> entry = historyList.get(i);
				String emptyText = lang.getMessage("placeholder.empty");
				String time = String.valueOf(entry.getOrDefault("time", emptyText));
				String rawAction = String.valueOf(entry.getOrDefault("action", ""));
				String action = formatHistoryAction(rawAction, lang);
				String duration = String.valueOf(entry.getOrDefault("duration", ""));
				String reason = String.valueOf(entry.getOrDefault("reason", ""));
				String operator = String.valueOf(entry.getOrDefault("operator", ""));
				String displayDuration = duration.isEmpty() ? "-" : duration;
				String displayReason = reason.isEmpty() ? "-" : reason;
				String displayOperator = operator.isEmpty() ? "-" : operator;
				sender.sendMessage(Component.text(
						lang.getMessage("command.history-entry", Map.of(
								"{index}", String.valueOf(displayIndex),
								"{time}", time,
								"{action}", action,
								"{duration}", displayDuration,
								"{reason}", displayReason,
								"{operator}", displayOperator
						))
				));
				displayIndex++;
			}
			return true;
		}

		sender.sendMessage(Component.text(lang.getMessage("command.unknown-subcommand")));
		return true;
	}

	private boolean handleStreamCommand(CommandSender sender, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			String message = lang.getMessage("stream.player-only");
			if (message == null || message.isBlank() || message.equals("stream.player-only")) {
				message = "Only players can use this command.";
			}
			sender.sendMessage(Component.text(message));
			return true;
		}

		if (!player.hasPermission("chadchat.stream")) {
			String message = lang.getMessage("stream.no-permission");
			if (message == null || message.isBlank() || message.equals("stream.no-permission")) {
				message = lang.getMessage("command.no-permission");
			}
			player.sendMessage(Component.text(message));
			return true;
		}

		boolean enabled = plugin.getStreamModeManager().toggle(player.getUniqueId());

		if (enabled) {
			String message = lang.getMessage("stream.enabled");
			if (message == null || message.isBlank() || message.equals("stream.enabled")) {
				message = "Stream mode enabled. You will now hide chat from other players.";
			}
			player.sendMessage(Component.text(message));
		} else {
			String message = lang.getMessage("stream.disabled");
			if (message == null || message.isBlank() || message.equals("stream.disabled")) {
				message = "Stream mode disabled. You can now see chat from other players again.";
			}
			player.sendMessage(Component.text(message));
		}

		return true;
	}

	private boolean isIgnoreSubcommand(String subcommand) {
		return subcommand.equalsIgnoreCase("ignore")
				|| subcommand.equalsIgnoreCase("block")
				|| subcommand.equalsIgnoreCase("unignore")
				|| subcommand.equalsIgnoreCase("unblock")
				|| subcommand.equalsIgnoreCase("ignorelist");
	}

	private boolean handleIgnoreCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("ignore.player-only")));
			return true;
		}

		if (!player.hasPermission("chadchat.ignore")) {
			player.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		String subcommand = args[0].toLowerCase();

		if (subcommand.equals("ignorelist")) {
			return handleIgnoreList(player, lang);
		}

		if (args.length < 2) {
			if (subcommand.equals("ignore")) {
				player.sendMessage(Component.text(lang.getMessage("ignore.usage-ignore")));
				return true;
			}
			if (subcommand.equals("block")) {
				player.sendMessage(Component.text(lang.getMessage("ignore.usage-block")));
				return true;
			}
			if (subcommand.equals("unignore")) {
				player.sendMessage(Component.text(lang.getMessage("ignore.usage-unignore")));
				return true;
			}
			if (subcommand.equals("unblock")) {
				player.sendMessage(Component.text(lang.getMessage("ignore.usage-unblock")));
				return true;
			}
			return true;
		}

		Player target = Bukkit.getPlayerExact(args[1]);
		if (target == null || !target.isOnline()) {
			player.sendMessage(Component.text(lang.getMessage("ignore.target-not-found-online")));
			return true;
		}

		if (player.getUniqueId().equals(target.getUniqueId())) {
			player.sendMessage(Component.text(lang.getMessage("ignore.cannot-ignore-self")));
			return true;
		}

		if (subcommand.equals("ignore") || subcommand.equals("block")) {
			boolean added = plugin.getIgnoreManager().ignorePlayer(player.getUniqueId(), target.getUniqueId());

			if (added) {
				player.sendMessage(Component.text(
						lang.getMessage("ignore.ignore-added", Map.of(
								"{player}", target.getName()
						))
				));
			} else {
				player.sendMessage(Component.text(
						lang.getMessage("ignore.ignore-already-added", Map.of(
								"{player}", target.getName()
						))
				));
			}
			return true;
		}

		if (subcommand.equals("unignore") || subcommand.equals("unblock")) {
			boolean removed = plugin.getIgnoreManager().unignorePlayer(player.getUniqueId(), target.getUniqueId());

			if (removed) {
				player.sendMessage(Component.text(
						lang.getMessage("ignore.ignore-removed", Map.of(
								"{player}", target.getName()
						))
				));
			} else {
				player.sendMessage(Component.text(
						lang.getMessage("ignore.ignore-not-found", Map.of(
								"{player}", target.getName()
						))
				));
			}
			return true;
		}

		return true;
	}

	private boolean handleIgnoreList(Player player, LanguageManager lang) {
		Set<UUID> ignoredSet = plugin.getIgnoreManager().getIgnoredPlayers(player.getUniqueId());

		if (ignoredSet.isEmpty()) {
			player.sendMessage(Component.text(lang.getMessage("ignore.list-empty")));
			return true;
		}

		List<String> names = new ArrayList<>();
		for (UUID uuid : ignoredSet) {
			if (uuid == null) {
				continue;
			}

			OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(uuid);
			String name = offlinePlayer.getName();

			if (name == null || name.isBlank()) {
				name = uuid.toString();
			}

			names.add(name);
		}

		names.sort(String.CASE_INSENSITIVE_ORDER);

		player.sendMessage(Component.text(
				lang.getMessage("ignore.list-header", Map.of(
						"{count}", String.valueOf(names.size())
				))
		));

		for (String name : names) {
			player.sendMessage(Component.text(
					lang.getMessage("ignore.list-entry", Map.of(
							"{player}", name
					))
			));
		}

		return true;
	}

	private boolean handleTranslateCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!hasAnyTranslatePermission(sender)) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("language")) {
			if (!canUseTranslateLanguage(sender)) {
				sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
				return true;
			}
			return handleTranslateLanguageCommand(sender, args, lang);
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("view")) {
			if (!canUseTranslateView(sender)) {
				sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
				return true;
			}
			return handleTranslateViewCommand(sender, args, lang);
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("quota")) {
			if (!canUseTranslateQuota(sender)) {
				sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
				return true;
			}
			return handleTranslateQuotaCommand(sender, lang);
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("info")) {
			if (!canUseTranslateInfo(sender)) {
				sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
				return true;
			}
			return handleTranslateInfoCommand(sender, lang);
		}

		List<String> usages = new ArrayList<>();

		if (canUseTranslateLanguage(sender)) {
			usages.add(lang.getMessage("translation.language-usage"));
		}
		if (canUseTranslateView(sender)) {
			usages.add(lang.getMessage("translation.view-usage"));
		}
		if (canUseTranslateQuota(sender)) {
			usages.add(lang.getMessage("translation.quota-usage"));
		}
		if (canUseTranslateInfo(sender)) {
			usages.add(lang.getMessage("translation.info-usage"));
		}

		if (usages.isEmpty()) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		for (String usage : usages) {
			sender.sendMessage(Component.text(usage));
		}

		if (canUseTranslateLanguage(sender)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.available-languages-header")));
			for (String line : buildSupportedLanguageDisplayLines(lang)) {
				sender.sendMessage(Component.text(line));
			}
		}

		return true;
	}

	private boolean handleTranslateLanguageCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.player-only")));
			return true;
		}

		if (args.length < 3) {
			player.sendMessage(Component.text(lang.getMessage("translation.language-usage")));
			return true;
		}

		String inputLanguageCode = args[2];
		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		String resolvedLanguageCode = profileManager.findSupportedLanguageCode(inputLanguageCode);

		if (resolvedLanguageCode == null) {
			player.sendMessage(Component.text(lang.getMessage("translation.unsupported-language")));
			return true;
		}

		TranslationProfile profile = profileManager.loadOrCreateProfile(player.getUniqueId());
		profile.setTargetLanguage(resolvedLanguageCode);
		profileManager.saveProfile(profile);

		player.sendMessage(Component.text(
				lang.getMessage("translation.language-set", Map.of(
						"{language}", resolvedLanguageCode
				))
		));
		return true;
	}

	private boolean handleTranslateViewCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.player-only")));
			return true;
		}

		if (args.length < 3) {
			player.sendMessage(Component.text(lang.getMessage("translation.view-usage")));
			return true;
		}

		if (!plugin.getConfig().getBoolean("translation.enabled", true)) {
			player.sendMessage(Component.text(lang.getMessage("translation.disabled")));
			return true;
		}

		String messageId = args[2];
		final TranslatableMessage message = plugin.getTranslationMessageRegistry().getMessage(messageId);

		if (message == null) {
			player.sendMessage(Component.text(lang.getMessage("translation.not-found")));
			return true;
		}

		final TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		final TranslationProfile profile = profileManager.loadOrCreateProfile(player.getUniqueId());

		profileManager.refillQuotaIfNeeded(player, profile);

		String profileLanguage = profile.getTargetLanguage();
		final String targetLanguage = (profileLanguage == null || profileLanguage.isBlank())
				? profileManager.getDefaultLanguage()
				: profileLanguage;

		if (!profileManager.isSupportedLanguage(targetLanguage)) {
			player.sendMessage(Component.text(lang.getMessage("translation.unsupported-language")));
			return true;
		}

		final String originalText = message.getOriginalMessage();
		int maxLength = plugin.getConfig().getInt("translation.max-length", 200);

		if (originalText == null || originalText.isBlank()) {
			player.sendMessage(Component.text(lang.getMessage("translation.empty-message")));
			return true;
		}

		if (originalText.length() > maxLength) {
			player.sendMessage(Component.text(lang.getMessage("translation.too-long")));
			return true;
		}

		final boolean quotaEnabled = plugin.getConfig().getBoolean("translation.quota.enabled", true);
		if (quotaEnabled && profile.getRemainingQuota() <= 0) {
			player.sendMessage(Component.text(lang.getMessage("translation.quota-exceeded")));
			return true;
		}

		if (plugin.getUntranslatableMessageRegistry().isUntranslatable(messageId)) {
			String reason = plugin.getUntranslatableMessageRegistry().getReason(messageId);
			String displayReason = (reason == null || reason.isBlank()) ? "untranslatable" : reason;

			player.sendMessage(Component.text(
					lang.getMessage("translation.untranslatable", Map.of(
							"{reason}", displayReason
					))
			));
			return true;
		}

		String cachedTranslation = plugin.getTranslationCacheManager().getCachedTranslation(messageId, targetLanguage);
		if (cachedTranslation != null) {
			player.sendMessage(Component.text(
					lang.getMessage("translation.result", Map.of(
							"{sender}", message.getSenderName(),
							"{language}", targetLanguage,
							"{text}", cachedTranslation
					))
			));
			return true;
		}

		player.sendMessage(Component.text(lang.getMessage("translation.translating")));

		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			TranslationResult result = plugin.getTranslationService().translate(originalText, targetLanguage);

			Bukkit.getScheduler().runTask(plugin, () -> {
				Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId());
				if (onlinePlayer == null || !onlinePlayer.isOnline()) {
					return;
				}

				if (!result.isSuccess()) {
					if ("UNTRANSLATABLE_CONTENT".equalsIgnoreCase(result.getErrorMessage())) {
						plugin.getUntranslatableMessageRegistry().markUntranslatable(messageId, "unsafe-content");
						onlinePlayer.sendMessage(Component.text(
								lang.getMessage("translation.untranslatable", Map.of(
										"{reason}", "unsafe-content"
								))
						));
						return;
					}

					onlinePlayer.sendMessage(Component.text(
							lang.getMessage("translation.failed", Map.of(
									"{reason}", result.getErrorMessage()
							))
					));
					return;
				}

				plugin.getTranslationCacheManager().cacheTranslation(messageId, targetLanguage, result.getTranslatedText());

				if (quotaEnabled) {
					profile.setRemainingQuota(Math.max(0, profile.getRemainingQuota() - 1));
					profileManager.saveProfile(profile);
				}

				onlinePlayer.sendMessage(Component.text(
						lang.getMessage("translation.result", Map.of(
								"{sender}", message.getSenderName(),
								"{language}", targetLanguage,
								"{text}", result.getTranslatedText()
						))
				));
			});
		});

		return true;
	}

	private boolean handleTranslateQuotaCommand(CommandSender sender, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.player-only")));
			return true;
		}

		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		TranslationProfile profile = profileManager.loadOrCreateProfile(player.getUniqueId());

		profileManager.refillQuotaIfNeeded(player, profile);
		profileManager.saveProfile(profile);

		String languageCode = profile.getTargetLanguage();
		if (languageCode == null || languageCode.isBlank()) {
			languageCode = profileManager.getDefaultLanguage();
		}

		player.sendMessage(Component.text(
				lang.getMessage("translation.quota-language", Map.of(
						"{language}", languageCode
				))
		));

		player.sendMessage(Component.text(
				lang.getMessage("translation.quota-remaining", Map.of(
						"{amount}", String.valueOf(profile.getRemainingQuota())
				))
		));

		return true;
	}

	private boolean handleQuotaAdminCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!sender.hasPermission("chadchat.quota.admin")) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		if (args.length < 3 || !args[1].equalsIgnoreCase("translate")) {
			sendQuotaAdminUsage(sender, lang);
			return true;
		}

		String action = args[2].toLowerCase();
		if (action.equals("check")) {
			if (args.length < 4) {
				sendQuotaAdminUsage(sender, lang);
				return true;
			}
			return handleQuotaAdminCheck(sender, args[3], lang);
		}

		if (action.equals("add") || action.equals("reduce") || action.equals("set")) {
			if (args.length < 5) {
				sendQuotaAdminUsage(sender, lang);
				return true;
			}

			String playerName = args[3];
			String amountText = args[4];
			int amount;

			try {
				amount = Integer.parseInt(amountText);
			} catch (NumberFormatException e) {
				sender.sendMessage(Component.text(getQuotaAdminInvalidAmountMessage(lang)));
				return true;
			}

			if (amount < 0) {
				sender.sendMessage(Component.text(getQuotaAdminInvalidAmountMessage(lang)));
				return true;
			}

			return handleQuotaAdminModify(sender, action, playerName, amount, lang);
		}

		sendQuotaAdminUsage(sender, lang);
		return true;
	}

	private boolean handleQuotaAdminCheck(CommandSender sender, String playerName, LanguageManager lang) {
		OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
		if (!target.hasPlayedBefore() && !target.isOnline()) {
			sender.sendMessage(Component.text(getQuotaAdminPlayerNotFoundMessage(lang)));
			return true;
		}

		String targetName = target.getName() != null ? target.getName() : playerName;
		TranslationProfile profile = plugin.getTranslationProfileManager().loadOrCreateProfile(target.getUniqueId());

		if (target.isOnline() && target.getPlayer() != null) {
			plugin.getTranslationProfileManager().refillQuotaIfNeeded(target.getPlayer(), profile);
			plugin.getTranslationProfileManager().saveProfile(profile);
		}

		sender.sendMessage(Component.text(
				getQuotaAdminCheckMessage(lang, targetName, profile.getRemainingQuota())
		));
		return true;
	}

	private boolean handleQuotaAdminModify(CommandSender sender, String action, String playerName, int amount, LanguageManager lang) {
		OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
		if (!target.hasPlayedBefore() && !target.isOnline()) {
			sender.sendMessage(Component.text(getQuotaAdminPlayerNotFoundMessage(lang)));
			return true;
		}

		String targetName = target.getName() != null ? target.getName() : playerName;
		UUID targetUuid = target.getUniqueId();
		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();

		boolean success;
		if (action.equals("add")) {
			success = profileManager.addQuota(targetUuid, amount);
		} else if (action.equals("reduce")) {
			success = profileManager.reduceQuota(targetUuid, amount);
		} else if (action.equals("set")) {
			success = profileManager.setQuota(targetUuid, amount);
		} else {
			sendQuotaAdminUsage(sender, lang);
			return true;
		}

		if (!success) {
			sender.sendMessage(Component.text(getQuotaAdminInvalidAmountMessage(lang)));
			return true;
		}

		TranslationProfile updatedProfile = profileManager.loadOrCreateProfile(targetUuid);
		int balance = updatedProfile.getRemainingQuota();

		if (action.equals("add")) {
			sender.sendMessage(Component.text(
					getQuotaAdminAddSuccessMessage(lang, targetName, amount, balance)
			));
			return true;
		}

		if (action.equals("reduce")) {
			sender.sendMessage(Component.text(
					getQuotaAdminReduceSuccessMessage(lang, targetName, amount, balance)
			));
			return true;
		}

		sender.sendMessage(Component.text(
				getQuotaAdminSetSuccessMessage(lang, targetName, balance)
		));
		return true;
	}

	private void sendQuotaAdminUsage(CommandSender sender, LanguageManager lang) {
		String message = lang.getMessage("translation.quota-admin-usage");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-usage")) {
			message = "Usage: /chadchat quota translate <add|reduce|set|check> <player> [amount]";
		}
		sender.sendMessage(Component.text(message));
	}

	private String getQuotaAdminPlayerNotFoundMessage(LanguageManager lang) {
		String message = lang.getMessage("translation.quota-admin-player-not-found");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-player-not-found")) {
			return "Player not found.";
		}
		return message;
	}

	private String getQuotaAdminInvalidAmountMessage(LanguageManager lang) {
		String message = lang.getMessage("translation.quota-admin-invalid-amount");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-invalid-amount")) {
			return "Amount must be a non-negative integer.";
		}
		return message;
	}

	private String getQuotaAdminCheckMessage(LanguageManager lang, String playerName, int balance) {
		String message = lang.getMessage("translation.quota-admin-check");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-check")) {
			message = "{player}'s translation quota: {balance}";
		}
		return message
				.replace("{player}", playerName)
				.replace("{balance}", String.valueOf(balance));
	}

	private String getQuotaAdminAddSuccessMessage(LanguageManager lang, String playerName, int amount, int balance) {
		String message = lang.getMessage("translation.quota-admin-add-success");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-add-success")) {
			message = "Added {amount} translation quota to {player}. New balance: {balance}";
		}
		return message
				.replace("{amount}", String.valueOf(amount))
				.replace("{player}", playerName)
				.replace("{balance}", String.valueOf(balance));
	}

	private String getQuotaAdminReduceSuccessMessage(LanguageManager lang, String playerName, int amount, int balance) {
		String message = lang.getMessage("translation.quota-admin-reduce-success");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-reduce-success")) {
			message = "Reduced {amount} translation quota from {player}. New balance: {balance}";
		}
		return message
				.replace("{amount}", String.valueOf(amount))
				.replace("{player}", playerName)
				.replace("{balance}", String.valueOf(balance));
	}

	private String getQuotaAdminSetSuccessMessage(LanguageManager lang, String playerName, int balance) {
		String message = lang.getMessage("translation.quota-admin-set-success");
		if (message == null || message.isBlank() || message.equals("translation.quota-admin-set-success")) {
			message = "Set {player}'s translation quota to {balance}.";
		}
		return message
				.replace("{player}", playerName)
				.replace("{balance}", String.valueOf(balance));
	}

	private boolean hasAnyTranslatePermission(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.language")
				|| sender.hasPermission("chadchat.translate.view")
				|| sender.hasPermission("chadchat.translate.quota")
				|| sender.hasPermission("chadchat.translate.info");
	}

	private boolean canUseTranslateInfo(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.info");
	}

	private boolean canUseTranslateLanguage(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.language");
	}

	private boolean canUseTranslateView(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.view");
	}

	private boolean canUseTranslateQuota(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.quota");
	}

	private String getLanguageDisplayName(LanguageManager lang, String languageCode) {
		String key = "translation-language-names." + languageCode;
		String value = lang.getMessage(key);

		if (value == null || value.isBlank() || value.equals(key)) {
			return languageCode;
		}

		return value;
	}

	private List<String> buildSupportedLanguageDisplayLines(LanguageManager lang) {
		List<String> lines = new ArrayList<>();

		for (String languageCode : plugin.getConfig().getStringList("translation.supported-languages")) {
			String displayName = getLanguageDisplayName(lang, languageCode);
			lines.add(languageCode + " - " + displayName);
		}

		lines.sort(Comparator.naturalOrder());
		return lines;
	}

	private String formatHistoryAction(String action, LanguageManager lang) {
		if (action == null || action.isEmpty()) {
			return lang.getMessage("placeholder.history-no-record");
		}
		if (action.equalsIgnoreCase("mute")) {
			return lang.getMessage("placeholder.history-action-mute");
		}
		if (action.equalsIgnoreCase("unmute")) {
			return lang.getMessage("placeholder.history-action-unmute");
		}
		return action;
	}

	private boolean handleTranslateInfoCommand(CommandSender sender, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.player-only")));
			return true;
		}

		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		TranslationProfile profile = profileManager.loadOrCreateProfile(player.getUniqueId());

		profileManager.refillQuotaIfNeeded(player, profile);
		profileManager.saveProfile(profile);

		String languageCode = profile.getTargetLanguage();
		if (languageCode == null || languageCode.isBlank()) {
			languageCode = profileManager.getDefaultLanguage();
		}

		String currentLanguageDisplay = languageCode + " - " + getLanguageDisplayName(lang, languageCode);

		player.sendMessage(Component.text(
				lang.getMessage("translation.info-language", Map.of(
						"{language}", currentLanguageDisplay
				))
		));

		player.sendMessage(Component.text(
				lang.getMessage("translation.info-quota", Map.of(
						"{amount}", String.valueOf(profile.getRemainingQuota())
				))
		));

		player.sendMessage(Component.text(lang.getMessage("translation.info-supported-languages-header")));

		for (String line : buildSupportedLanguageDisplayLines(lang)) {
			player.sendMessage(Component.text(line));
		}

		return true;
	}
}