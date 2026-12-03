package basementhost.randomchad.listener;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.model.CheckResult;
import basementhost.randomchad.model.ModerationResult;
import basementhost.randomchad.service.HybridModerationService;
import basementhost.randomchad.util.ChatTextUtil;
import basementhost.randomchad.util.TimeUtil;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ChatListener implements Listener {

	private final ChadchatPlugin plugin;

	public ChatListener(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
	public void onPlayerChat(AsyncChatEvent event) {
		UUID senderId = event.getPlayer().getUniqueId();
		Component displayMessage = event.message();
		String plainMessage = PlainTextComponentSerializer.plainText().serialize(displayMessage);
		Set<Audience> viewers = Set.copyOf(event.viewers());
		ChatRenderer renderer = event.renderer();
		event.setCancelled(true);

		// Finish handling the event here; player state and placeholders belong on the server thread.
		Runnable processMessage = () -> {
			Player player = Bukkit.getPlayer(senderId);
			if (player != null && player.isOnline()) {
				processPlayerMessage(player, displayMessage, plainMessage, viewers, renderer);
			}
		};
		if (event.isAsynchronous()) {
			Bukkit.getScheduler().runTask(plugin, processMessage);
		} else {
			processMessage.run();
		}
	}

	private void processPlayerMessage(Player player, Component displayMessage, String plainMessage,
			Set<Audience> viewers, ChatRenderer renderer) {
		if (isMutedAndHandle(player)) {
			return;
		}

		if (!checkRateLimit(player, plainMessage)) {
			return;
		}

		if (plugin.getWhitelistManager().isWhitelisted(player, plainMessage)) {
			broadcastPlayerMessage(player, displayMessage, plainMessage, viewers, renderer);
			return;
		}

		HybridModerationService hybridService = (HybridModerationService) plugin.getModerationService();

		if (!hybridService.shouldUseAiPath(player, plainMessage)) {
			ModerationResult moderationResult = hybridService.moderateLocalOnly(player, plainMessage);
			handleModerationResult(player, displayMessage, plainMessage, moderationResult, viewers, renderer);
			return;
		}

		hybridService.moderateAsync(player, plainMessage).thenAccept(moderationResult -> {
			if (!plugin.isEnabled()) {
				return;
			}
			Bukkit.getScheduler().runTask(plugin, () -> {
				Player onlinePlayer = Bukkit.getPlayer(player.getUniqueId());
				if (onlinePlayer == null || !onlinePlayer.isOnline()) {
					return;
				}

				handleModerationResult(onlinePlayer, displayMessage, plainMessage, moderationResult, viewers, renderer);
			});
		});
	}

	private boolean isMutedAndHandle(Player player) {
		if (player.hasPermission("chadchat.bypass.mute")) {
			return false;
		}

		if (!plugin.getMuteManager().isMuted(player.getUniqueId())) {
			return false;
		}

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
					plugin.getMuteManager().getRemainingMuteMillis(player.getUniqueId()),
				plugin.getLanguageManager()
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

	private boolean checkRateLimit(Player player, String plainMessage) {
		if (player.hasPermission("chadchat.bypass.rate-limit")) {
			return true;
		}

		int messageLength = plainMessage.length();
		CheckResult result = plugin.getChatRateLimiter().checkAndRecord(player.getUniqueId(), messageLength);

		if (!result.isAllowed()) {
			player.sendMessage(Component.text(result.getReason()));
			return false;
		}

		return true;
	}

	private void handleModerationResult(Player player, Component displayMessage, String plainMessage,
			ModerationResult moderationResult, Set<Audience> viewers, ChatRenderer renderer) {
		logModerationResult(player, moderationResult);

		if (moderationResult.isFlagged()) {
			plugin.getModerationActionHandler().applyFlaggedResult(player, plainMessage, moderationResult);

			if (!moderationResult.shouldReplace()) {
				return;
			}
		}

		if (moderationResult.shouldReplace()) {
			String replacement = moderationResult.getFinalMessage();
			broadcastPlayerMessage(player, Component.text(replacement), replacement, viewers, renderer);
			return;
		}
		broadcastPlayerMessage(player, displayMessage, plainMessage, viewers, renderer);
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

	private Component buildChatLine(Player player, Component displayMessage, Component translateButton) {
		String format = plugin.getChatFormatForPlayer(player);
		if (format == null || format.isEmpty()) {
			format = "{translate_button} {player_name}: {message}";
		}

		format = applyPlaceholders(player, format);
		format = convertInternalPlaceholdersToMiniMessageTags(format);

		Component playerPrefixComponent = ChatTextUtil.parseColors(plugin.getPlayerPrefixForChat(player));
		Component playerSuffixComponent = ChatTextUtil.parseColors(plugin.getPlayerSuffixForChat(player));
		Component playerNameComponent = plugin.getDisplayNameForChat(player);
		// Explicit message colors take precedence over the surrounding chat format.
		return ChatTextUtil.parseFormat(
				format,
				Placeholder.component("translate_button", translateButton),
				Placeholder.component("player_prefix", playerPrefixComponent),
				Placeholder.component("player_suffix", playerSuffixComponent),
				Placeholder.component("player_name", playerNameComponent),
				Placeholder.component("message", displayMessage)
		);
	}

	private String convertInternalPlaceholdersToMiniMessageTags(String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}

		return text
				.replace("{translate_button}", "<translate_button>")
				.replace("{player_prefix}", "<player_prefix>")
				.replace("{player_suffix}", "<player_suffix>")
				.replace("{player_name}", "<player_name>")
				.replace("{message}", "<message>");
	}

	private void broadcastPlayerMessage(Player sender, Component displayMessage, String plainMessage,
			Set<Audience> viewers, ChatRenderer renderer) {
		Component customChatLine = null;
		if (plugin.isChatDisplayEnabled()) {
			customChatLine = buildChatLine(sender, displayMessage, buildTranslateButton(sender, plainMessage));
		}
		Component displayName = sender.displayName();

		// Keep the event's recipients so another plugin's visibility choices are respected.
		for (Audience audience : viewers) {
			if (audience instanceof Player viewer) {
				if (!viewer.isOnline() || shouldHideByStreamMode(sender, viewer)) {
					continue;
				}
				if (shouldHideOriginalMessageForViewer(sender, viewer)) {
					Component replacement = buildBlockedPlaceholderForViewer(sender, viewer);
					if (replacement != null) {
						viewer.sendMessage(replacement);
					}
					continue;
				}
			}

			// Disabling our layout keeps the renderer already supplied by Paper or another plugin.
			Component chatLine = customChatLine != null
					? customChatLine
					: renderer.render(sender, displayName, displayMessage, audience);
			audience.sendMessage(chatLine);
		}
	}

	private boolean shouldHideByStreamMode(Player sender, Player viewer) {
		if (sender == null || viewer == null) {
			return false;
		}

		if (sender.getUniqueId().equals(viewer.getUniqueId())) {
			return false;
		}

		return plugin.getStreamModeManager().isEnabled(viewer.getUniqueId());
	}

	private boolean shouldHideOriginalMessageForViewer(Player sender, Player viewer) {
		if (sender == null || viewer == null) {
			return false;
		}

		if (!plugin.getConfig().getBoolean("ignore-system.enabled", true)) {
			return false;
		}

		if (sender.getUniqueId().equals(viewer.getUniqueId())) {
			return false;
		}

		return plugin.getIgnoreManager().isIgnoring(viewer.getUniqueId(), sender.getUniqueId());
	}

	private Component buildBlockedPlaceholderForViewer(Player sender, Player viewer) {
		String mode = plugin.getConfig().getString("ignore-system.blocked-message-display.mode", "hidden");
		if (mode == null) {
			mode = "hidden";
		}

		mode = mode.trim().toLowerCase();

		if (mode.equals("hidden")) {
			return null;
		}

		if (!mode.equals("placeholder")) {
			return null;
		}

		String format = plugin.getConfig().getString("ignore-system.blocked-message-display.format", "");
		Map<String, String> values = Map.of("player", sender.getName());
		LanguageManager lang = plugin.getLanguageManager();
		// Old config files may still contain the previous bundled Chinese default.
		if (format.isBlank() || format.equals("<gray>[来自 {player} 的已屏蔽信息]</gray>")) {
			return lang.getFormattedMessage("ignore.blocked-message-display", values);
		}
		try {
			return LanguageManager.format(applyPlaceholders(viewer, format), values);
		} catch (ParsingException e) {
			return lang.getFormattedMessage("ignore.blocked-message-display", values);
		}
	}

	private Component buildTranslateButton(Player player, String message) {
		if (!plugin.getConfig().getBoolean("translation.enabled", true)) {
			return Component.empty();
		}

		String buttonText = plugin.getConfig().getString("translation.button.text", "[🌐]");
		if (buttonText == null || buttonText.isBlank()) {
			return Component.empty();
		}

		String messageId = plugin.getTranslationMessageRegistry()
				.registerMessage(player.getUniqueId(), player.getName(), message);

		String hoverText = plugin.getLanguageManager().getMessage("translation.button-hover");

		return ChatTextUtil.parseColors(buttonText).colorIfAbsent(NamedTextColor.AQUA)
				.clickEvent(ClickEvent.runCommand("/chadchat translate view " + messageId))
				.hoverEvent(HoverEvent.showText(Component.text(hoverText)));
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
