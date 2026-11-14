package basementhost.randomchad.integration;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.lang.LanguageManager;
import basementhost.randomchad.util.TimeUtil;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

// PAPI expansion
public class ChadchatPlaceholderExpansion extends PlaceholderExpansion {
	private final ChadchatPlugin plugin;

	public ChadchatPlaceholderExpansion(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public @NotNull String getIdentifier() {
		return "chadchat";
	}

	@Override
	public @NotNull String getAuthor() {
		return String.join(", ", plugin.getPluginMeta().getAuthors());
	}

	@Override
	public @NotNull String getVersion() {
		return plugin.getPluginMeta().getVersion();
	}

	@Override
	public boolean persist() {
		return true;
	}

	@Override
	public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
		if (player == null) {
			return "";
		}

		UUID uuid = player.getUniqueId();
		LanguageManager lang = plugin.getLanguageManager();
		String playerName = player.getName();

		if (params.equalsIgnoreCase("mute_prefix")) {
			return plugin.getMuteDisplayManager().getMutePrefix(player);
		}

		if (params.equalsIgnoreCase("mute_status")) {
			if (!plugin.getMuteManager().isMuted(uuid)) {
				return lang.getMessage("placeholder.mute-status-not-muted");
			}

			if (plugin.getMuteManager().isPermanentlyMuted(uuid)) {
				return lang.getMessage("placeholder.mute-status-permanent-muted");
			}

			return lang.getMessage("placeholder.mute-status-temp-muted");
		}

		if (params.equalsIgnoreCase("is_muted")) {
			return String.valueOf(plugin.getMuteManager().isMuted(uuid));
		}

		if (params.equalsIgnoreCase("mute_remaining")) {
			if (!plugin.getMuteManager().isMuted(uuid)) {
				return lang.getMessage("placeholder.none");
			}

			if (plugin.getMuteManager().isPermanentlyMuted(uuid)) {
				return lang.getMessage("placeholder.permanent");
			}

			return TimeUtil.formatRemainingTime(
					plugin.getMuteManager().getRemainingMuteMillis(uuid)
			);
		}

		if (params.equalsIgnoreCase("mute_expire_at")) {
			if (!plugin.getMuteManager().isMuted(uuid)) {
				return lang.getMessage("placeholder.none");
			}

			if (plugin.getMuteManager().isPermanentlyMuted(uuid)) {
				return lang.getMessage("placeholder.permanent");
			}

			long mutedUntil = plugin.getMuteManager().getMutedUntil(uuid);
			return TimeUtil.formatTimestamp(mutedUntil);
		}

		if (params.equalsIgnoreCase("mute_reason")) {
			if (!plugin.getMuteManager().isMuted(uuid)) {
				return lang.getMessage("placeholder.empty");
			}

			String reason = plugin.getMuteManager().getReason(uuid);
			return (reason == null || reason.isEmpty()) ? lang.getMessage("placeholder.empty") : reason;
		}

		if (params.equalsIgnoreCase("mute_operator")) {
			if (!plugin.getMuteManager().isMuted(uuid)) {
				return lang.getMessage("placeholder.empty");
			}

			String operator = plugin.getMuteManager().getOperator(uuid);
			return (operator == null || operator.isEmpty()) ? lang.getMessage("placeholder.empty") : operator;
		}
		if (params.equalsIgnoreCase("history_count")) {
			return String.valueOf(
					plugin.getHistoryManager().getHistoryCountByPlayerName(playerName)
			);
		}
		if (params.equalsIgnoreCase("last_action")) {
			java.util.Map<String, Object> lastEntry =
					plugin.getHistoryManager().getLastHistoryByPlayerName(playerName);
			if (lastEntry == null) {
				return lang.getMessage("placeholder.history-no-record");
			}
			Object action = lastEntry.get("action");
			if (action == null) {
				return lang.getMessage("placeholder.history-no-record");
			}
			return formatHistoryAction(String.valueOf(action), lang);
		}
		if (params.equalsIgnoreCase("last_reason")) {
			java.util.Map<String, Object> lastEntry =
					plugin.getHistoryManager().getLastHistoryByPlayerName(playerName);
			if (lastEntry == null) {
				return lang.getMessage("placeholder.history-no-record");
			}
			Object reason = lastEntry.get("reason");
			String reasonText = reason == null ? "" : String.valueOf(reason);
			return reasonText.isEmpty() ? lang.getMessage("placeholder.empty") : reasonText;
		}
		if (params.equalsIgnoreCase("last_operator")) {
			java.util.Map<String, Object> lastEntry =
					plugin.getHistoryManager().getLastHistoryByPlayerName(playerName);
			if (lastEntry == null) {
				return lang.getMessage("placeholder.history-no-record");
			}
			Object operator = lastEntry.get("operator");
			String operatorText = operator == null ? "" : String.valueOf(operator);
			return operatorText.isEmpty() ? lang.getMessage("placeholder.empty") : operatorText;
		}

		return null;
	}
	private String formatHistoryAction(String action, LanguageManager lang) {
		if (action == null || action.isEmpty()) {
			return lang.getMessage("placeholder.history-no-record");
		}

		if (action.equalsIgnoreCase("mute")) {
			return lang.getMessage("placeholder.history-action-mute");
		}

		if (action.equalsIgnoreCase("unmute")) {
			return lang.getMessage("placeholder.history-action-unmute");
		}

		return action;
	}
}
