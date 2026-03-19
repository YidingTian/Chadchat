package basementhost.randomchad;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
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

		if (!player.hasPermission("chadchat.bypass.mute")) {
			if (plugin.getMuteManager().isMuted(player.getUniqueId())) {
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
				return;
			}
		}

		String plainMessage = PlainTextComponentSerializer.plainText().serialize(event.message());

		ModerationResult moderationResult = plugin.getModerationService().moderate(player, plainMessage);
		plugin.getLogger().info(
				"Moderation result: player=" + player.getName()
						+ ", category=" + moderationResult.getCategory()
						+ ", score=" + moderationResult.getScore()
						+ ", original=\"" + moderationResult.getOriginalMessage() + "\""
						+ ", normalized=\"" + moderationResult.getNormalizedMessage() + "\""
		);
		if (moderationResult.isFlagged()) {
			plugin.getModerationLogManager().log(player, moderationResult);
			player.sendMessage(Component.text(
					"§c[警告] 你的消息触发了聊天审核："
							+ moderationResult.getCategory()
							+ " (分数: " + moderationResult.getScore() + ")"
			));
			if (moderationResult.shouldReplace()) {
				event.message(Component.text(moderationResult.getFinalMessage()));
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
								"§c你已因累计聊天违规达到 " + strikeCount + " 次，被自动禁言。"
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
						} else if ("keep".equalsIgnoreCase(strikeAfterMuteMode)) {
							// do nothing
						}
					}
				}
			}
		}

		if (player.hasPermission("chadchat.bypass.rate-limit")) {
			return;
		}

		int messageLength = plainMessage.length();
		CheckResult result = plugin.getChatRateLimiter().checkAndRecord(player.getUniqueId(), messageLength);

		if (!result.isAllowed()) {
			event.setCancelled(true);
			player.sendMessage(Component.text(result.getReason()));
		}
	}
}