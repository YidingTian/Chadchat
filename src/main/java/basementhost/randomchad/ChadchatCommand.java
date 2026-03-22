package basementhost.randomchad;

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

import java.util.Map;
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
			plugin.getMuteDisplayManager().refreshAllOnlinePlayers();
			plugin.restartMuteRefreshTask();
			plugin.getWhitelistManager().reload();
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
			java.util.List<java.util.Map<String, Object>> historyList =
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

	private boolean handleTranslateCommand(CommandSender sender, String[] args, LanguageManager lang) {
		if (!sender.hasPermission("chadchat.translate")) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("language")) {
			return handleTranslateLanguageCommand(sender, args, lang);
		}

		if (args.length >= 2 && args[1].equalsIgnoreCase("view")) {
			return handleTranslateViewCommand(sender, args, lang);
		}

		sender.sendMessage(Component.text(lang.getMessage("translation.language-usage")));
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

		if (profileManager.resetQuotaIfNeeded(profile)) {
			profileManager.saveProfile(profile);
		}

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

		final boolean quotaEnabled = plugin.getConfig().getBoolean("translation.daily-quota.enabled", true);
		if (quotaEnabled && profile.getRemainingQuota() <= 0) {
			player.sendMessage(Component.text(lang.getMessage("translation.quota-exceeded")));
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
						"[Translation] " + message.getSenderName() + " (" + targetLanguage + "): " + result.getTranslatedText()
				));
			});
		});

		return true;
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
}