package basementhost.randomchad;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.Map;

public class ChatListener implements Listener {

	private final ChadchatPlugin plugin;

	public ChatListener(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@EventHandler
	public void onPlayerChat(AsyncChatEvent event) {
		Player player = event.getPlayer();
		String plainMessage = PlainTextComponentSerializer.plainText().serialize(event.message());

		if (isMutedAndHandle(player, event)) {
			return;
		}

		if (!checkRateLimit(player, plainMessage, event)) {
			return;
		}

		HybridModerationService hybridService = (HybridModerationService) plugin.getModerationService();

		if (!hybridService.shouldUseAiPath(player, plainMessage)) {
			ModerationResult moderationResult = hybridService.moderateLocalOnly(player, plainMessage);
			handleModerationResultSync(event, player, plainMessage, moderationResult);
			return;
		}

		event.setCancelled(true);

		hybridService.moderateAsync(player, plainMessage).thenAccept(moderationResult -> {
			Bukkit.getScheduler().runTask(plugin, () -> {
				Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId());
				if (onlinePlayer == null || !onlinePlayer.isOnline()) {
					return;
				}

				handleModerationResultAsync(onlinePlayer, plainMessage, moderationResult);
			});
		});
	}

	private boolean isMutedAndHandle(Player player, AsyncChatEvent event) {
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

	private boolean checkRateLimit(Player player, String plainMessage, AsyncChatEvent event) {
		if (player.hasPermission("chadchat.bypass.rate-limit")) {
			return true;
		}

		int messageLength = plainMessage.length();
		CheckResult result = plugin.getChatRateLimiter().checkAndRecord(player.getUniqueId(), messageLength);

		if (!result.isAllowed()) {
			event.setCancelled(true);
			player.sendMessage(Component.text(result.getReason()));
			return false;
		}

		return true;
	}

	private void handleModerationResultSync(AsyncChatEvent event, Player player, String plainMessage, ModerationResult moderationResult) {
		logModerationResult(player, moderationResult);

		if (moderationResult.isFlagged()) {
			applyFlaggedResult(player, plainMessage, moderationResult);
			if (moderationResult.shouldReplace()) {
				event.message(Component.text(moderationResult.getFinalMessage()));
			}
			return;
		}

		event.message(Component.text(plainMessage));
	}

	private void handleModerationResultAsync(Player player, String plainMessage, ModerationResult moderationResult) {
		logModerationResult(player, moderationResult);

		if (moderationResult.isFlagged()) {
			applyFlaggedResult(player, plainMessage, moderationResult);
		}

		String finalMessage = moderationResult.shouldReplace()
				? moderationResult.getFinalMessage()
				: plainMessage;

		broadcastPlayerMessage(player, finalMessage);
	}

	private void logModerationResult(Player player, ModerationResult moderationResult) {
		if (!plugin.isDebugSectionEnabled("moderation-result")) {
			return;
		}

		plugin.getLogger().info(
				"Moderation result: player=" + player.getName()
						+ ", category=" + moderationResult.getCategory()
						+ ", score=" + moderationResult.getScore()
						+ ", original=\"" + moderationResult.getOriginalMessage() + "\""
						+ ", normalized=\"" + moderationResult.getNormalizedMessage() + "\""
		);
	}

	private void applyFlaggedResult(Player player, String originalMessage, ModerationResult moderationResult) {
		plugin.getModerationLogManager().log(player, moderationResult);

		sendGenericModerationWarning(player);
		notifyStaffReview(player, originalMessage, moderationResult);

		int strikeCount = plugin.getModerationStrikeManager().addStrike(player.getUniqueId());
		plugin.getLogger().info("Moderation strike count for " + player.getName() + ": " + strikeCount);

		if (plugin.getConfig().getBoolean("moderation.auto-mute.enabled", false)) {
			AutoMuteStage stage = plugin.findMatchingAutoMuteStage(strikeCount);
			if (stage != null && !plugin.getMuteManager().isMuted(player.getUniqueId())) {
				long mutedUntil = System.currentTimeMillis() + (stage.getDurationSeconds() * 1000L);
				String operatorName = plugin.getConfig().getString("moderation.auto-mute.operator-name", "AutoModeration");

				plugin.getMuteManager().mutePlayer(
						player.getUniqueId(),
						player.getName(),
						mutedUntil,
						stage.getReason(),
						operatorName
				);

				player.sendMessage(Component.text(
						plugin.getLanguageManager().getMessage(
								"messages.auto-muted",
								Map.of("{strikes}", String.valueOf(strikeCount))
						)
				));

				plugin.getLogger().info(
						"Auto-muted player " + player.getName()
								+ " at strike count " + strikeCount
								+ " for " + stage.getDurationSeconds() + " seconds."
				);

				String strikeAfterMuteMode = plugin.getConfig().getString(
						"moderation.auto-mute.strike-after-mute.mode",
						"reset"
				);

				if ("reset".equalsIgnoreCase(strikeAfterMuteMode)) {
					plugin.getModerationStrikeManager().resetStrikes(player.getUniqueId());
				} else if ("set".equalsIgnoreCase(strikeAfterMuteMode)) {
					int strikeAfterMuteValue = plugin.getConfig().getInt(
							"moderation.auto-mute.strike-after-mute.value",
							0
					);
					plugin.getModerationStrikeManager().setStrikes(player.getUniqueId(), strikeAfterMuteValue);
				}
			}
		}
	}

	private void sendGenericModerationWarning(Player player) {
		player.sendMessage(Component.text(
				plugin.getLanguageManager().getMessage("messages.chat-review-warning")
		));
	}

	private void notifyStaffReview(Player player, String originalMessage, ModerationResult moderationResult) {
		if (!plugin.getConfig().getBoolean("staff-review.enabled", true)) {
			return;
		}

		String permission = plugin.getConfig().getString(
				"staff-review.permission",
				"chadchat.notify.review"
		);

		boolean notifySelf = plugin.getConfig().getBoolean("staff-review.notify-self", false);

		for (Player online : Bukkit.getOnlinePlayers()) {
			if (!online.hasPermission(permission)) {
				continue;
			}

			if (!notifySelf && online.getUniqueId().equals(player.getUniqueId())) {
				continue;
			}

			String message = plugin.getLanguageManager().getMessage(
					"messages.staff-review-notification",
					Map.of(
							"{player}", player.getName(),
							"{category}", String.valueOf(moderationResult.getCategory()),
							"{score}", String.valueOf(moderationResult.getScore()),
							"{reason}", safe(moderationResult.getReason()),
							"{message}", originalMessage == null ? "" : originalMessage
					)
			);

			online.sendMessage(Component.text(message));
		}
	}

	private String safe(String text) {
		return text == null ? "" : text;
	}

	private void broadcastPlayerMessage(Player player, String message) {
		Component chatLine = Component.text("<" + player.getName() + "> " + message);
		Bukkit.broadcast(chatLine);
	}
}