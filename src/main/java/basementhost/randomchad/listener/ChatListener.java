package basementhost.randomchad.listener;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.model.CheckResult;
import basementhost.randomchad.model.CrossServerChatMessage;
import basementhost.randomchad.model.ModerationResult;
import basementhost.randomchad.service.HybridModerationService;
import basementhost.randomchad.util.ChatTextUtil;
import basementhost.randomchad.util.CrossServerChatComponents;
import basementhost.randomchad.util.CrossServerChatFormat;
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

import java.util.ArrayList;
import java.util.HashSet;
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
				// A filtered viewer list can mean a local channel or a world-only conversation.
				boolean publicChat = plugin.getCrossServerChat() != null
						&& Bukkit.getOnlinePlayers().stream().allMatch(viewers::contains);
				processPlayerMessage(player, displayMessage, plainMessage, new Delivery(viewers, renderer, publicChat));
			}
		};
		if (event.isAsynchronous()) {
			Bukkit.getScheduler().runTask(plugin, processMessage);
		} else {
			processMessage.run();
		}
	}

	private void processPlayerMessage(Player player, Component displayMessage, String plainMessage, Delivery delivery) {
		if (isMutedAndHandle(player)) {
			return;
		}

		if (!checkRateLimit(player, plainMessage)) {
			return;
		}

		if (plugin.getWhitelistManager().isWhitelisted(player, plainMessage)) {
			broadcastPlayerMessage(player, displayMessage, plainMessage, delivery);
			return;
		}

		HybridModerationService hybridService = (HybridModerationService) plugin.getModerationService();

		if (!hybridService.shouldUseAiPath(player, plainMessage)) {
			ModerationResult moderationResult = hybridService.moderateLocalOnly(player, plainMessage);
			handleModerationResult(player, displayMessage, plainMessage, moderationResult, delivery);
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

				handleModerationResult(onlinePlayer, displayMessage, plainMessage, moderationResult, delivery);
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
			ModerationResult moderationResult, Delivery delivery) {
		logModerationResult(player, moderationResult);

		if (moderationResult.isFlagged()) {
			plugin.getModerationActionHandler().applyFlaggedResult(player, plainMessage, moderationResult);

			if (!moderationResult.shouldReplace()) {
				return;
			}
		}

		if (moderationResult.shouldReplace()) {
			String replacement = moderationResult.getFinalMessage();
			broadcastPlayerMessage(player, Component.text(replacement), replacement, delivery);
			return;
		}
		broadcastPlayerMessage(player, displayMessage, plainMessage, delivery);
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

	private void broadcastPlayerMessage(Player sender, Component displayMessage, String plainMessage, Delivery delivery) {
		Component customChatLine = null;
		if (plugin.isChatDisplayEnabled()) {
			customChatLine = buildChatLine(sender, displayMessage,
					buildTranslateButton(sender.getUniqueId(), sender.getName(), plainMessage, null));
		}
		Component displayName = sender.displayName();

		// Keep the event's recipients so another plugin's visibility choices are respected.
		for (Audience audience : delivery.viewers()) {
			if (audience instanceof Player viewer) {
				if (!viewer.isOnline() || shouldHideByStreamMode(sender.getUniqueId(), viewer)) {
					continue;
				}
				if (shouldHideOriginalMessageForViewer(sender.getUniqueId(), viewer)) {
					Component replacement = buildBlockedPlaceholderForViewer(sender.getName(), viewer);
					if (replacement != null) {
						viewer.sendMessage(replacement);
					}
					continue;
				}
			}

			// Disabling our layout keeps the renderer already supplied by Paper or another plugin.
			Component chatLine = customChatLine != null
					? customChatLine
					: delivery.renderer().render(sender, displayName, displayMessage, audience);
			audience.sendMessage(chatLine);
		}

		if (delivery.publicChat()) {
			// PlaceholderAPI needs the actual sender, which is available on this server.
			String formatContext = CrossServerChatFormat.capture(getCrossServerFormat(),
					token -> applyPlaceholders(sender, token), plugin.getPlayerPrefixForChat(sender),
					plugin.getPlayerSuffixForChat(sender),
					plugin.getConfig().getString("cross-server.server-displayname", ""));
			plugin.getCrossServerChat().enqueue(sender.getUniqueId(), sender.getName(),
					plugin.getDisplayNameForChat(sender), displayMessage, plainMessage, formatContext);
		}
	}

	public void receiveCrossServerChat(CrossServerChatMessage incoming) {
		var recipients = new ArrayList<Player>();
		Set<UUID> visibleTo = new HashSet<>();
		for (Player viewer : Bukkit.getOnlinePlayers()) {
			if (!shouldHideByStreamMode(incoming.senderId(), viewer)) {
				recipients.add(viewer);
				if (!shouldHideOriginalMessageForViewer(incoming.senderId(), viewer)) {
					visibleTo.add(viewer.getUniqueId());
				}
			}
		}
		if (recipients.isEmpty()) {
			return;
		}

		HybridModerationService moderation = (HybridModerationService) plugin.getModerationService();
		ModerationResult result = moderation.moderateReceivedChat(incoming.plainText());
		if (result.isFlagged() && !result.shouldReplace()) {
			return;
		}

		Component chatLine = Component.empty();
		if (!visibleTo.isEmpty()) {
			String text = result.shouldReplace() ? result.getFinalMessage() : incoming.plainText();
			Component body = result.shouldReplace() ? Component.text(text)
					: CrossServerChatComponents.decode(incoming.body(), text, true);
			Component name = CrossServerChatComponents.decode(incoming.displayName(), incoming.senderName(), false);
			Component button = buildTranslateButton(incoming.senderId(), incoming.senderName(), text, visibleTo);
			chatLine = CrossServerChatFormat.render(getCrossServerFormat(), incoming.origin(), incoming.formatContext(),
					name, body, button);
		}

		for (Player viewer : recipients) {
			if (visibleTo.contains(viewer.getUniqueId())) {
				viewer.sendMessage(chatLine);
			} else {
				Component replacement = buildBlockedPlaceholderForViewer(incoming.senderName(), viewer);
				if (replacement != null) {
					viewer.sendMessage(replacement);
				}
			}
		}
	}

	private String getCrossServerFormat() {
		return plugin.getConfig().getString("cross-server-chat.format", CrossServerChatFormat.DEFAULT_FORMAT);
	}

	private boolean shouldHideByStreamMode(UUID senderId, Player viewer) {
		return !senderId.equals(viewer.getUniqueId()) && plugin.getStreamModeManager().isEnabled(viewer.getUniqueId());
	}

	private boolean shouldHideOriginalMessageForViewer(UUID senderId, Player viewer) {
		return plugin.getConfig().getBoolean("ignore-system.enabled", true)
				&& !senderId.equals(viewer.getUniqueId())
				&& plugin.getIgnoreManager().isIgnoring(viewer.getUniqueId(), senderId);
	}

	private Component buildBlockedPlaceholderForViewer(String senderName, Player viewer) {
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
		Map<String, String> values = Map.of("player", senderName);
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

	private Component buildTranslateButton(UUID senderId, String senderName, String message, Set<UUID> visibleTo) {
		if (!plugin.getConfig().getBoolean("translation.enabled", true)) {
			return Component.empty();
		}

		String buttonText = plugin.getConfig().getString("translation.button.text", "[🌐]");
		if (buttonText == null || buttonText.isBlank()) {
			return Component.empty();
		}

		String messageId = plugin.getTranslationMessageRegistry()
				.registerMessage(senderId, senderName, message, visibleTo);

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

	private record Delivery(Set<Audience> viewers, ChatRenderer renderer, boolean publicChat) {}
}
