package basementhost.randomchad.command;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.manager.TranslationProfileManager;
import basementhost.randomchad.model.TranslatableMessage;
import basementhost.randomchad.model.TranslationProfile;
import basementhost.randomchad.model.TranslationResult;
import basementhost.randomchad.service.ConfigSyncService;
import basementhost.randomchad.storage.PlayerModerationStore.Mute;
import basementhost.randomchad.util.TimeUtil;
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
import java.util.function.Consumer;
import java.util.function.Function;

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

		if (args[0].equalsIgnoreCase("sync")) {
			return handleSync(sender, args, lang);
		}

		if (args[0].equalsIgnoreCase("reload")) {
			if (!plugin.reloadLocalConfiguration()) {
				sender.sendMessage(Component.text(lang.getMessage("cross-server.reload-invalid")));
				return true;
			}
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
			boolean permanent = durationMillis == -1;
			long until = permanent ? -1 : System.currentTimeMillis() + durationMillis;
			Mute mute = new Mute(until, reason, operatorName);
			plugin.updateMute(targetUuid, targetName, mute, permanent ? "permanent" : durationInput, operatorName,
					false, changed -> {
						Player online = target.getPlayer();
						if (online != null) {
							plugin.getMuteDisplayManager().updatePlayerDisplay(online);
						}
						String displayReason = mute.reason().isEmpty() ? lang.getMessage("placeholder.empty") : mute.reason();
						String key = permanent ? "command.mute-success-permanent" : "command.mute-success-temp";
						sender.sendMessage(Component.text(lang.getMessage(key, Map.of("{player}", targetName,
								"{time}", TimeUtil.formatMuteDuration(durationInput, lang), "{reason}", displayReason))));
					}, () -> storageUnavailable(sender));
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
			plugin.updateMute(targetUuid, targetName, null, "", operatorName, false, changed -> {
				if (!changed) {
					sender.sendMessage(Component.text(lang.getMessage("command.player-not-muted")));
					return;
				}
				Player online = target.getPlayer();
				if (online != null) {
					plugin.getMuteDisplayManager().updatePlayerDisplay(online);
				}
				sender.sendMessage(Component.text(lang.getMessage("command.unmute-success", Map.of("{player}", targetName))));
			}, () -> storageUnavailable(sender));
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
			String displayReason = (reason == null || reason.isEmpty()) ? lang.getMessage("placeholder.empty") : reason;
			String operator = plugin.getMuteManager().getOperator(targetUuid);
			String displayOperator = lang.getOperatorDisplayName(operator);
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
					plugin.getMuteManager().getRemainingMuteMillis(targetUuid), lang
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
				String displayDuration = duration.isEmpty() ? emptyText : TimeUtil.formatMuteDuration(duration, lang);
				String displayReason = reason.isEmpty() ? emptyText : reason;
				String displayOperator = lang.getOperatorDisplayName(operator);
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
			sender.sendMessage(Component.text(lang.getMessage("stream.player-only")));
			return true;
		}

		if (!player.hasPermission("chadchat.stream")) {
			player.sendMessage(Component.text(lang.getMessage("stream.no-permission")));
			return true;
		}

		boolean enabled = plugin.getStreamModeManager().toggle(player.getUniqueId());
		player.sendMessage(Component.text(lang.getMessage(enabled ? "stream.enabled" : "stream.disabled")));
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

		boolean ignore = subcommand.equals("ignore") || subcommand.equals("block");
		plugin.updateIgnore(player.getUniqueId(), target.getUniqueId(), ignore, changed -> {
			String key = ignore
					? (changed ? "ignore.ignore-added" : "ignore.ignore-already-added")
					: (changed ? "ignore.ignore-removed" : "ignore.ignore-not-found");
			player.sendMessage(Component.text(lang.getMessage(key, Map.of("{player}", target.getName()))));
		}, () -> storageUnavailable(player));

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

		editProfile(player, player.getUniqueId(), null, profile -> {
			profile.setTargetLanguage(resolvedLanguageCode);
			return resolvedLanguageCode;
		}, language -> player.sendMessage(Component.text(
				lang.getMessage("translation.language-set", Map.of("{language}", language)))));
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
		final TranslatableMessage message = plugin.getTranslationMessageRegistry().getMessage(messageId, player.getUniqueId());

		if (message == null || !canViewCrossServerTranslation(player, message)) {
			player.sendMessage(Component.text(lang.getMessage("translation.not-found")));
			return true;
		}

		editProfile(player, player.getUniqueId(), player, Function.identity(),
				profile -> viewTranslation(player, lang, messageId, message, profile));
		return true;
	}

	private boolean canViewCrossServerTranslation(Player viewer, TranslatableMessage message) {
		UUID viewerId = viewer.getUniqueId();
		return !message.isCrossServer() || message.getSenderUuid().equals(viewerId)
				|| (!plugin.getStreamModeManager().isEnabled(viewerId)
						&& (!plugin.getConfig().getBoolean("ignore-system.enabled", true)
								|| !plugin.getIgnoreManager().isIgnoring(viewerId, message.getSenderUuid())));
	}

	private void viewTranslation(Player player, LanguageManager lang, String messageId,
								 TranslatableMessage message, TranslationProfile profile) {
		if (!player.isOnline() || !canViewCrossServerTranslation(player, message)) {
			return;
		}

		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		String profileLanguage = profile.getTargetLanguage();
		final String targetLanguage = (profileLanguage == null || profileLanguage.isBlank())
				? profileManager.getDefaultLanguage()
				: profileLanguage;

		if (profileManager.findSupportedLanguageCode(targetLanguage) == null) {
			player.sendMessage(Component.text(lang.getMessage("translation.unsupported-language")));
			return;
		}

		final String originalText = message.getOriginalMessage();
		int maxLength = plugin.getConfig().getInt("translation.max-length", 200);

		if (originalText == null || originalText.isBlank()) {
			player.sendMessage(Component.text(lang.getMessage("translation.empty-message")));
			return;
		}

		if (originalText.length() > maxLength) {
			player.sendMessage(Component.text(lang.getMessage("translation.too-long")));
			return;
		}

		final boolean quotaEnabled = plugin.getConfig().getBoolean("translation.quota.enabled", true);
		if (quotaEnabled && profile.getRemainingQuota() <= 0) {
			player.sendMessage(Component.text(lang.getMessage("translation.quota-exceeded")));
			return;
		}

		if (plugin.getUntranslatableMessageRegistry().isUntranslatable(messageId)) {
			String reason = plugin.getUntranslatableMessageRegistry().getReason(messageId);
			String displayReason = lang.getMessageOrDefault("translation.reasons." + reason,
					lang.getMessage("translation.reasons.unsafe-content"));

			player.sendMessage(Component.text(
					lang.getMessage("translation.untranslatable", Map.of(
							"{reason}", displayReason
					))
			));
			return;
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
			return;
		}

		player.sendMessage(Component.text(lang.getMessage("translation.translating")));

		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			TranslationResult result = plugin.getTranslationService().translate(originalText, targetLanguage);

			Bukkit.getScheduler().runTask(plugin, () -> {
				Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId());
				if (onlinePlayer == null || !onlinePlayer.isOnline() || !canViewCrossServerTranslation(onlinePlayer, message)) {
					return;
				}

				if (!result.isSuccess()) {
					if ("UNTRANSLATABLE_CONTENT".equalsIgnoreCase(result.getErrorMessage())) {
						plugin.getUntranslatableMessageRegistry().markUntranslatable(messageId, "unsafe-content");
						onlinePlayer.sendMessage(Component.text(
								lang.getMessage("translation.untranslatable", Map.of(
										"{reason}", lang.getMessage("translation.reasons.unsafe-content")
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

				Runnable deliver = () -> {
					plugin.getTranslationCacheManager().cacheTranslation(messageId, targetLanguage, result.getTranslatedText());
					if (onlinePlayer.isOnline() && canViewCrossServerTranslation(onlinePlayer, message)) {
						onlinePlayer.sendMessage(Component.text(lang.getMessage("translation.result", Map.of(
								"{sender}", message.getSenderName(), "{language}", targetLanguage,
								"{text}", result.getTranslatedText()))));
					}
				};
				if (!quotaEnabled) {
					deliver.run();
					return;
				}
				editProfile(onlinePlayer, onlinePlayer.getUniqueId(), null, current -> {
					if (current.getRemainingQuota() <= 0) {
						return false;
					}
					current.setRemainingQuota(current.getRemainingQuota() - 1);
					return true;
				}, charged -> {
					if (charged) {
						deliver.run();
					} else {
						onlinePlayer.sendMessage(Component.text(lang.getMessage("translation.quota-exceeded")));
					}
				});
			});
		});

	}

	private boolean handleTranslateQuotaCommand(CommandSender sender, LanguageManager lang) {
		if (!(sender instanceof Player player)) {
			sender.sendMessage(Component.text(lang.getMessage("translation.player-only")));
			return true;
		}

		editProfile(player, player.getUniqueId(), player, Function.identity(),
				profile -> showTranslationQuota(player, lang, profile));
		return true;
	}

	private void showTranslationQuota(Player player, LanguageManager lang, TranslationProfile profile) {
		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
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
				sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-invalid-amount")));
				return true;
			}

			if (amount < 0) {
				sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-invalid-amount")));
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
			sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-player-not-found")));
			return true;
		}

		String targetName = target.getName() != null ? target.getName() : playerName;
		editProfile(sender, target.getUniqueId(), target.getPlayer(), Function.identity(),
				profile -> sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-check",
						Map.of("{player}", targetName, "{balance}", String.valueOf(profile.getRemainingQuota()))))));
		return true;
	}

	private boolean handleQuotaAdminModify(CommandSender sender, String action, String playerName, int amount, LanguageManager lang) {
		OfflinePlayer target = Bukkit.getOfflinePlayer(playerName);
		if (!target.hasPlayedBefore() && !target.isOnline()) {
			sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-player-not-found")));
			return true;
		}

		String targetName = target.getName() != null ? target.getName() : playerName;
		UUID targetUuid = target.getUniqueId();
		editProfile(sender, targetUuid, null, profile -> {
			int balance = profile.getRemainingQuota();
			int updated = switch (action) {
				case "add" -> (int) Math.min(Integer.MAX_VALUE, (long) balance + amount);
				case "reduce" -> Math.max(0, balance - amount);
				case "set" -> amount;
				default -> throw new IllegalArgumentException("Unknown quota action");
			};
			profile.setRemainingQuota(updated);
			return updated;
		}, balance -> sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-" + action + "-success",
				Map.of("{player}", targetName, "{amount}", String.valueOf(amount),
						"{balance}", String.valueOf(balance))))));
		return true;
	}

	private <T> void editProfile(CommandSender sender, UUID uuid, Player refillPlayer,
								 Function<TranslationProfile, T> operation, Consumer<T> complete) {
		plugin.getTranslationProfileManager().edit(uuid, refillPlayer, operation, complete,
				() -> storageUnavailable(sender));
	}

	private void storageUnavailable(CommandSender sender) {
		sender.sendMessage(Component.text(plugin.getLanguageManager().getMessage("cross-server.storage-unavailable")));
	}

	private boolean handleSync(CommandSender sender, String[] args, LanguageManager lang) {
		ConfigSyncService sync = plugin.getConfigSyncService();
		if (sync == null) {
			sender.sendMessage(Component.text(lang.getMessage("cross-server.inactive")));
			return true;
		}
		if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
			var status = sync.status();
			String state = lang.getMessage("cross-server.state." + status.state());
			sender.sendMessage(Component.text(lang.getMessage("cross-server.status", Map.of(
					"{leader}", status.leader() == null ? "-" : status.leader(),
					"{head}", String.valueOf(status.version()), "{applied}", String.valueOf(sync.appliedVersion()),
					"{state}", state))));
			return true;
		}
		Consumer<ConfigSyncService.Operation> reply = result -> {
			if (result.version() > 0) {
				sender.sendMessage(Component.text(lang.getMessage("cross-server.published",
						Map.of("{version}", String.valueOf(result.version())))));
			} else if (result.error() != null) {
				sender.sendMessage(Component.text(lang.getMessage("cross-server.rejected", Map.of("{reason}", result.error()))));
			} else {
				sender.sendMessage(Component.text(lang.getMessage("cross-server.storage-unavailable")));
			}
		};
		if (args.length == 2 && args[1].equalsIgnoreCase("publish")) {
			sync.publish(reply);
			return true;
		}
		if (args.length == 3 && args[1].equalsIgnoreCase("rollback")) {
			try {
				long version = Long.parseLong(args[2]);
				if (version > 0) {
					sync.rollback(version, reply);
					return true;
				}
			} catch (NumberFormatException ignored) {
				// Show the command usage below.
			}
		}
		sender.sendMessage(Component.text(lang.getMessage("cross-server.usage")));
		return true;
	}

	private void sendQuotaAdminUsage(CommandSender sender, LanguageManager lang) {
		sender.sendMessage(Component.text(lang.getMessage("translation.quota-admin-usage")));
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
		return lang.getMessageOrDefault("translation-language-names." + languageCode, languageCode);
	}

	private List<String> buildSupportedLanguageDisplayLines(LanguageManager lang) {
		List<String> lines = new ArrayList<>();

		for (String languageCode : plugin.getConfig().getStringList("translation.supported-languages")) {
			String displayName = getLanguageDisplayName(lang, languageCode);
			lines.add(lang.getMessage("translation.language-option", Map.of("{code}", languageCode, "{name}", displayName)));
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

		editProfile(player, player.getUniqueId(), player, Function.identity(),
				profile -> showTranslationInfo(player, lang, profile));
		return true;
	}

	private void showTranslationInfo(Player player, LanguageManager lang, TranslationProfile profile) {
		TranslationProfileManager profileManager = plugin.getTranslationProfileManager();
		String languageCode = profile.getTargetLanguage();
		if (languageCode == null || languageCode.isBlank()) {
			languageCode = profileManager.getDefaultLanguage();
		}

		String currentLanguageDisplay = lang.getMessage("translation.language-option",
				Map.of("{code}", languageCode, "{name}", getLanguageDisplayName(lang, languageCode)));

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
	}
}
