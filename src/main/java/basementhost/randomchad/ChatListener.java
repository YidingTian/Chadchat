package basementhost.randomchad;

import io.papermc.paper.event.player.AsyncChatEvent;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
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
			event.setCancelled(true);
			broadcastPlayerMessage(player, plainMessage);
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
				event.setCancelled(true);
				broadcastPlayerMessage(player, moderationResult.getFinalMessage());
			} else {
				event.setCancelled(true);
			}
			return;
		}

		event.setCancelled(true);
		broadcastPlayerMessage(player, plainMessage);
	}

	private void handleModerationResultAsync(Player player, String plainMessage, ModerationResult moderationResult) {
		logModerationResult(player, moderationResult);

		if (moderationResult.isFlagged()) {
			plugin.getModerationActionHandler().applyFlaggedResult(player, plainMessage, moderationResult);

			if (!moderationResult.shouldReplace()) {
				return;
			}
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

	private Component buildChatLine(Player player, String message, Component translateButton) {
		String format = applyPlaceholders(player, plugin.getChatFormat());
		Component result = Component.empty();
		int index = 0;
		while (index < format.length()) {
			int nextTranslateButton = format.indexOf("{translate_button}", index);
			int nextPlayerName = format.indexOf("{player_name}", index);
			int nextMessage = format.indexOf("{message}", index);
			int nextPlaceholder = -1;
			String matchedPlaceholder = null;
			if (nextTranslateButton != -1 && (nextPlaceholder == -1 || nextTranslateButton < nextPlaceholder)) {
				nextPlaceholder = nextTranslateButton;
				matchedPlaceholder = "{translate_button}";
			}
			if (nextPlayerName != -1 && (nextPlaceholder == -1 || nextPlayerName < nextPlaceholder)) {
				nextPlaceholder = nextPlayerName;
				matchedPlaceholder = "{player_name}";
			}
			if (nextMessage != -1 && (nextPlaceholder == -1 || nextMessage < nextPlaceholder)) {
				nextPlaceholder = nextMessage;
				matchedPlaceholder = "{message}";
			}
			if (nextPlaceholder == -1) {
				result = result.append(Component.text(format.substring(index)));
				break;
			}
			if (nextPlaceholder > index) {
				result = result.append(Component.text(format.substring(index, nextPlaceholder)));
			}
			if ("{translate_button}".equals(matchedPlaceholder)) {
				result = result.append(translateButton);
			} else if ("{player_name}".equals(matchedPlaceholder)) {
				result = result.append(Component.text(player.getName(), NamedTextColor.YELLOW));
			} else if ("{message}".equals(matchedPlaceholder)) {
				result = result.append(Component.text(message, NamedTextColor.WHITE));
			}
			index = nextPlaceholder + matchedPlaceholder.length();
		}
		return result;
	}

	private void broadcastPlayerMessage(Player player, String message) {
		String messageId = plugin.getTranslationMessageRegistry()
				.registerMessage(player.getUniqueId(), player.getName(), message);

		Component translateButton = Component.text("[🌐]", NamedTextColor.AQUA)
				.clickEvent(ClickEvent.runCommand("/chadchat translate view " + messageId))
				.hoverEvent(HoverEvent.showText(Component.text("Press to get translation")));

		Component chatLine = buildChatLine(player, message, translateButton);

		Bukkit.broadcast(chatLine);
	}

	private String applyPlaceholders(Player player, String text) {
		if (text == null) {
			return "";
		}
		if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
			return text;
		}
		return PlaceholderAPI.setPlaceholders(player, text);
	}
}