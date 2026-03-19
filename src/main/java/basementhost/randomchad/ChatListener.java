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