package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.model.AutoMuteStage;
import basementhost.randomchad.model.ModerationResult;
import basementhost.randomchad.storage.PlayerModerationStore.Mute;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Locale;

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

				Mute mute = new Mute(mutedUntil, stage.getReason(), operatorName);
				plugin.updateMute(player.getUniqueId(), player.getName(), mute, "", operatorName, true, changed -> {
					if (!changed) {
						return;
					}
					player.sendMessage(plugin.getLanguageManager().getFormattedMessage(
							"messages.auto-muted", Map.of("strikes", String.valueOf(strikeCount))));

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
				}, () -> plugin.getLogger().warning("Could not save automatic ChadChat mute."));
			}
		}
	}

	private void sendGenericModerationWarning(Player player) {
		player.sendMessage(plugin.getLanguageManager().getFormattedMessage("messages.chat-review-warning", Map.of()));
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
		LanguageManager lang = plugin.getLanguageManager();
		String category = moderationResult.getCategory().name();
		String categoryLabel = lang.getMessageOrDefault("moderation.categories." + category.toLowerCase(Locale.ROOT), category);

		for (Player online : Bukkit.getOnlinePlayers()) {
			if (!online.hasPermission(permission)) {
				continue;
			}

			if (!notifySelf && online.getUniqueId().equals(player.getUniqueId())) {
				continue;
			}

			online.sendMessage(lang.getFormattedMessage(
					"messages.staff-review-notification",
					Map.of(
							"player", player.getName(),
							"category", categoryLabel,
							"score", String.valueOf(moderationResult.getScore()),
							"reason", safe(moderationResult.getReason()),
							"message", safe(originalContent)
					)
			));
		}
	}

	private String safe(String text) {
		return text == null ? "" : text;
	}
}
