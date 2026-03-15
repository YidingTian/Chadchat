package basementhost.randomchad;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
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
			Player target = Bukkit.getPlayerExact(args[1]);
			if (target == null) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			String durationInput = args[2];
			long durationMillis = TimeUtil.parseDurationToMillis(durationInput);
			if (durationMillis == -2) {
				sender.sendMessage(Component.text(lang.getMessage("command.invalid-duration")));
				return true;
			}
			UUID targetUuid = target.getUniqueId();
			if (durationMillis == -1) {
				plugin.getMuteManager().mutePlayer(targetUuid, target.getName(), -1, "Permanent mute");
				plugin.getMuteDisplayManager().updatePlayerDisplay(target);
				sender.sendMessage(Component.text(
						lang.getMessage("command.mute-success-permanent", Map.of(
								"{player}", target.getName()
						))
				));
				return true;
			}
			long mutedUntil = System.currentTimeMillis() + durationMillis;
			plugin.getMuteManager().mutePlayer(targetUuid, target.getName(), mutedUntil, "Temporary mute");
			plugin.getMuteDisplayManager().updatePlayerDisplay(target);
			sender.sendMessage(Component.text(
					lang.getMessage("command.mute-success-temp", Map.of(
							"{player}", target.getName(),
							"{time}", durationInput
					))
			));
			return true;
		}
		if (args[0].equalsIgnoreCase("unmute")) {
			if (args.length < 2) {
				sender.sendMessage(Component.text(lang.getMessage("command.unmute-usage")));
				return true;
			}
			Player target = Bukkit.getPlayerExact(args[1]);
			if (target == null) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-found")));
				return true;
			}
			UUID targetUuid = target.getUniqueId();
			if (!plugin.getMuteManager().hasMuteRecord(targetUuid) || !plugin.getMuteManager().isMuted(targetUuid)) {
				sender.sendMessage(Component.text(lang.getMessage("command.player-not-muted")));
				return true;
			}
			plugin.getMuteManager().unmutePlayer(targetUuid);
			plugin.getMuteDisplayManager().updatePlayerDisplay(target);
			sender.sendMessage(Component.text(
					lang.getMessage("command.unmute-success", Map.of(
							"{player}", target.getName()
					))
			));
			return true;
		}
		sender.sendMessage(Component.text(lang.getMessage("command.unknown-subcommand")));
		return true;
	}
}