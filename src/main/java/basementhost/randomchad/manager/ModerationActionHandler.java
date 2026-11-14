package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.AutoMuteStage;
import basementhost.randomchad.model.ModerationResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;

public class ModerationActionHandler {
	private final ChadchatPlugin plugin;

	public ModerationActionHandler(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	public void applyFlaggedResult(Player player, String originalContent, ModerationResult moderationResult) {
		plugin.getModerationLogManager().log(player, moderationResult);

		sendGenericModerationWarning(player);
		notifyStaffReview(player, originalContent, moderationResult);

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

	private void notifyStaffReview(Player player, String originalContent, ModerationResult moderationResult) {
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
							"{message}", originalContent == null ? "" : originalContent
					)
			);

			online.sendMessage(Component.text(message));
		}
	}

	private String safe(String text) {
		return text == null ? "" : text;
	}
}