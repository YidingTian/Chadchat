package basementhost.randomchad;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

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

		if (plugin.getWhitelistManager().isWhitelisted(player, plainMessage)) {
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
						plugin.getLanguageManager().getMessage(
								"messages.muted-permanent-with-reason",
								java.util.Map.of("{reason}", reason)
						)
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
						plugin.getLanguageManager().getMessage(
								"messages.muted-temporary-with-reason",
								java.util.Map.of(
										"{time}", remainingTime,
										"{reason}", reason
								)
						)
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
			plugin.getModerationActionHandler().applyFlaggedResult(player, plainMessage, moderationResult);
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
			plugin.getModerationActionHandler().applyFlaggedResult(player, plainMessage, moderationResult);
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

	private void broadcastPlayerMessage(Player player, String message) {
		Component chatLine = Component.text("<" + player.getName() + "> " + message);
		Bukkit.broadcast(chatLine);
	}
}