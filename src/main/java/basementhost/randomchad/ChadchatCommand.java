package basementhost.randomchad;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.UUID;

// Handle commands
public class ChadchatCommand implements CommandExecutor {
	private final ChadchatPlugin plugin;
	public ChadchatCommand(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		LanguageManager lang = plugin.getLanguageManager();
		String operatorName = (sender instanceof Player) ? sender.getName() : "CONSOLE";
		if (!sender.hasPermission("chadchat.admin")) {
			sender.sendMessage(Component.text(lang.getMessage("command.no-permission")));
			return true;
		}
		if (args.length == 0) {
			sender.sendMessage(Component.text(lang.getMessage("command.usage")));
			return true;
		}
		if (args[0].equalsIgnoreCase("reload")) {
			plugin.reloadConfig();
			plugin.getLanguageManager().loadLanguage();
			plugin.getMuteManager().reloadMuteFile();
			plugin.getMuteDisplayManager().refreshAllOnlinePlayers();
			plugin.restartMuteRefreshTask();
			sender.sendMessage(Component.text(plugin.getLanguageManager().getMessage("command.reload-success")));
			return true;
		}
		if (args[0].equalsIgnoreCase("mute")) {
			if (args.length < 3) {
				sender.sendMessage(Component.text(lang.getMessage("command.mute-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			String durationInput = args[2];
			long durationMillis = TimeUtil.parseDurationToMillis(durationInput);
			if (durationMillis == -2) {
				sender.sendMessage(Component.text(lang.getMessage("command.invalid-duration")));
				return true;
			}
			String reason = "";
			if (args.length >= 4) {
				StringBuilder reasonBuilder = new StringBuilder();
				for (int i = 3; i < args.length; i++) {
					reasonBuilder.append(args[i]);
					if (i < args.length - 1) {
						reasonBuilder.append(" ");
					}
				}
				reason = reasonBuilder.toString();
			}
			if (durationMillis == -1) {
				plugin.getMuteManager().mutePlayer(targetUuid, targetName, -1, reason, operatorName);
				if (target.isOnline() && target.getPlayer() != null) {
					plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
				}
				String displayReason = reason.isEmpty() ? "-" : reason;
				sender.sendMessage(Component.text(
						lang.getMessage("command.mute-success-permanent", Map.of(
								"{player}", targetName,
								"{reason}", displayReason
						))
				));
				return true;
			}
			long mutedUntil = System.currentTimeMillis() + durationMillis;
			plugin.getMuteManager().mutePlayer(targetUuid, targetName, mutedUntil, reason, operatorName);
			if (target.isOnline() && target.getPlayer() != null) {
				plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
			}
			String displayReason = reason.isEmpty() ? "-" : reason;
			sender.sendMessage(Component.text(
					lang.getMessage("command.mute-success-temp", Map.of(
							"{player}", targetName,
							"{time}", durationInput,
							"{reason}", displayReason
					))
			));
			return true;
		}
		if (args[0].equalsIgnoreCase("unmute")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.unmute-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			if (!plugin.getMuteManager().hasMuteRecord(targetUuid) || !plugin.getMuteManager().isMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-muted")));
				return true;
			}
			plugin.getMuteManager().unmutePlayer(targetUuid);
			if (target.isOnline() && target.getPlayer() != null) {
				plugin.getMuteDisplayManager().updatePlayerDisplay(target.getPlayer());
			}
			sender.sendMessage(Component.text(
					lang.getMessage("command.unmute-success", Map.of(
							"{player}", targetName
					))
			));
			return true;
		}
		if (args[0].equalsIgnoreCase("status")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-usage")));
				return true;
			}
			OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
			if (!target.hasPlayedBefore() && !target.isOnline()) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String targetName = target.getName() != null ? target.getName() : args[1];
			UUID targetUuid = target.getUniqueId();
			sender.sendMessage(Component.text(lang.getMessage("command.status-header")));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-player", Map.of(
							"{player}", targetName
					))
			));
			if (!plugin.getMuteManager().isMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-state-not-muted")));
				return true;
			}
			String reason = plugin.getMuteManager().getReason(targetUuid);
			String displayReason = (reason == null || reason.isEmpty()) ? "-" : reason;
			String operator = plugin.getMuteManager().getOperator(targetUuid);
			String displayOperator = (operator == null || operator.isEmpty()) ? "-" : operator;
			if (plugin.getMuteManager().isPermanentlyMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.status-state-permanent")));
				sender.sendMessage(Component.text(
						lang.getMessage("command.status-reason", Map.of(
								"{reason}", displayReason
						))
				));
				sender.sendMessage(Component.text(
						lang.getMessage("command.status-operator", Map.of(
								"{operator}", displayOperator
						))
				));
				return true;
			}
			String remainingTime = TimeUtil.formatRemainingTime(
					plugin.getMuteManager().getRemainingMuteMillis(targetUuid)
			);
			sender.sendMessage(Component.text(lang.getMessage("command.status-state-temp")));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-remaining", Map.of(
							"{time}", remainingTime
					))
			));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-reason", Map.of(
							"{reason}", displayReason
					))
			));
			sender.sendMessage(Component.text(
					lang.getMessage("command.status-operator", Map.of(
							"{operator}", displayOperator
					))
			));
			return true;
		}
		sender.sendMessage(Component.text(lang.getMessage("command.unknown-subcommand")));
		return true;
	}
}