package basementhost.randomchad;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.List;
import java.util.Map;

public class CommandListener implements Listener {
	private final ChadchatPlugin plugin;
	private final java.util.Set<String> replayingCommands = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

	public CommandListener(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@EventHandler
	public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
		Player player = event.getPlayer();
		FileConfiguration config = plugin.getConfig();

		boolean trackedCommandsEnabled = config.getBoolean("tracked-commands.enabled");
		if (!trackedCommandsEnabled) {
			return;
		}

		String fullCommand = event.getMessage();
		if (fullCommand == null || fullCommand.length() <= 1) {
			return;
		}

		String replayKey = player.getUniqueId() + ":" + fullCommand;
		if (replayingCommands.remove(replayKey)) {
			return;
		}

		String commandWithoutSlash = fullCommand.substring(1).trim();
		if (commandWithoutSlash.isEmpty()) {
			return;
		}

		String[] parts = commandWithoutSlash.split("\\s+");
		if (parts.length == 0) {
			return;
		}

		String commandLabel = parts[0].toLowerCase();
		List<String> trackedCommands = config.getStringList("tracked-commands.list");

		String commandArguments = extractCommandContent(parts, commandLabel);

		if (!isTrackedCommand(commandLabel, trackedCommands)) {
			return;
		}

		if (isMutedAndHandle(player, event)) {
			return;
		}

		if (!checkRateLimit(player, fullCommand, event)) {
			return;
		}

		if (plugin.getWhitelistManager().isCommandWhitelisted(player, commandLabel)) {
			return;
		}

		if (!commandArguments.isEmpty() && plugin.getWhitelistManager().isWhitelisted(player, commandArguments)) {
			return;
		}

		HybridModerationService hybridService = (HybridModerationService) plugin.getModerationService();

		if (!hybridService.shouldUseAiPath(player, fullCommand)) {
			ModerationResult moderationResult = hybridService.moderateLocalOnly(player, fullCommand);
			handleModerationResultSync(event, player, fullCommand, moderationResult);
			return;
		}

		event.setCancelled(true);

		hybridService.moderateAsync(player, fullCommand).thenAccept(moderationResult -> {
			Bukkit.getScheduler().runTask(plugin, () -> {
				Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId());
				if (onlinePlayer == null || !onlinePlayer.isOnline()) {
					return;
				}

				handleModerationResultAsync(onlinePlayer, fullCommand, moderationResult);
			});
		});
	}

	private boolean isTrackedCommand(String commandLabel, List<String> trackedCommands) {
		for (String trackedCommand : trackedCommands) {
			if (trackedCommand == null || trackedCommand.isBlank()) {
				continue;
			}

			String normalizedTracked = trackedCommand.startsWith("/")
					? trackedCommand.substring(1)
					: trackedCommand;

			if (commandLabel.equalsIgnoreCase(normalizedTracked)) {
				return true;
			}
		}
		return false;
	}

	private boolean isMutedAndHandle(Player player, PlayerCommandPreprocessEvent event) {
		if (player.hasPermission("chadchat.bypass.mute")) {
			return false;
		}

		if (!plugin.getMuteManager().isMuted(player.getUniqueId())) {
			return false;
		}

		event.setCancelled(true);
		String reason = plugin.getMuteManager().getReason(player.getUniqueId());

		if (plugin.getMuteManager().isPermanentlyMuted(player.getUniqueId())) {
			if (reason != null && !reason.isEmpty()) {
				player.sendMessage(Component.text(
						plugin.getLanguageManager().getMessage("messages.muted-permanent-with-reason", Map.of(
								"{reason}", reason
						))
				));
			} else {
				player.sendMessage(Component.text(
						plugin.getLanguageManager().getMessage("messages.muted-permanent")
				));
			}
		} else {
			String remainingTime = TimeUtil.formatRemainingTime(
					plugin.getMuteManager().getRemainingMuteMillis(player.getUniqueId())
			);

			if (reason != null && !reason.isEmpty()) {
				player.sendMessage(Component.text(
						plugin.getLanguageManager().getMessage("messages.muted-temporary-with-reason", Map.of(
								"{time}", remainingTime,
								"{reason}", reason
						))
				));
			} else {
				player.sendMessage(Component.text(
						plugin.getLanguageManager().getMessage(
								"messages.muted-temporary",
								"{time}",
								remainingTime
						)
				));
			}
		}

		return true;
	}

	private boolean checkRateLimit(Player player, String fullCommand, PlayerCommandPreprocessEvent event) {
		if (player.hasPermission("chadchat.bypass.rate-limit")) {
			return true;
		}

		int commandLength = fullCommand.length();
		CheckResult result = plugin.getChatRateLimiter().checkAndRecord(player.getUniqueId(), commandLength);

		if (!result.isAllowed()) {
			event.setCancelled(true);
			player.sendMessage(Component.text(result.getReason()));
			return false;
		}

		return true;
	}

	private void handleModerationResultSync(PlayerCommandPreprocessEvent event, Player player, String fullCommand, ModerationResult moderationResult) {
		logModerationResult(player, moderationResult, fullCommand);

		if (moderationResult.isFlagged()) {
			event.setCancelled(true);
			plugin.getModerationActionHandler().applyFlaggedResult(player, fullCommand, moderationResult);
		}
	}

	private void handleModerationResultAsync(Player player, String fullCommand, ModerationResult moderationResult) {
		logModerationResult(player, moderationResult, fullCommand);

		if (moderationResult.isFlagged()) {
			plugin.getModerationActionHandler().applyFlaggedResult(player, fullCommand, moderationResult);
			return;
		}

		String replayKey = player.getUniqueId() + ":" + fullCommand;
		replayingCommands.add(replayKey);
		Bukkit.dispatchCommand(player, fullCommand.substring(1));
	}

	private String extractCommandContent(String[] parts, String commandLabel) {
		if (parts == null || parts.length <= 1) {
			debugCommandContent(commandLabel, 1, "");
			return "";
		}

		int configuredStartIndex = plugin.getConfig().getInt(
				"tracked-commands.content-start-index." + commandLabel,
				1
		);

		if (configuredStartIndex < 1) {
			configuredStartIndex = 1;
		}

		int startArrayIndex = configuredStartIndex;

		if (startArrayIndex >= parts.length) {
			debugCommandContent(commandLabel, configuredStartIndex, "");
			return "";
		}

		StringBuilder builder = new StringBuilder();
		for (int i = startArrayIndex; i < parts.length; i++) {
			builder.append(parts[i]);
			if (i < parts.length - 1) {
				builder.append(" ");
			}
		}

		String extracted = builder.toString().trim();
		debugCommandContent(commandLabel, configuredStartIndex, extracted);
		return extracted;
	}

	private void debugCommandContent(String commandLabel, int startIndex, String extractedContent) {
		if (!plugin.isDebugSectionEnabled("command-content")) {
			return;
		}

		String safeCommand = commandLabel == null ? "" : commandLabel;
		String safeContent = extractedContent == null ? "" : extractedContent;

		plugin.getLogger().info(
				"Command content extracted: command=\"" + safeCommand
						+ "\", start-index=" + startIndex
						+ ", extracted=\"" + safeContent + "\""
		);
	}

	private void logModerationResult(Player player, ModerationResult moderationResult, String fullCommand) {
		if (!plugin.isDebugSectionEnabled("moderation-result")) {
			return;
		}

		plugin.getLogger().info(
				"Command moderation result: player=" + player.getName()
						+ ", category=" + moderationResult.getCategory()
						+ ", score=" + moderationResult.getScore()
						+ ", command=\"" + fullCommand + "\""
						+ ", normalized=\"" + moderationResult.getNormalizedMessage() + "\""
		);
	}
}