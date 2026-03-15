package basementhost.randomchad;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import java.util.ArrayList;
import java.util.List;

// tab completion utility
public class ChadchatTabCompleter implements TabCompleter {
	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		List<String> completions = new ArrayList<>();
		if (!sender.hasPermission("chadchat.admin")) {
			return completions;
		}
		if (args.length == 1) {
			String input = args[0].toLowerCase();
			if ("reload".startsWith(input)) {
				completions.add("reload");
			}
			if ("mute".startsWith(input)) {
				completions.add("mute");
			}
			if ("unmute".startsWith(input)) {
				completions.add("unmute");
			}
			if ("status".startsWith(input)) {
				completions.add("status");
			}
			if ("history".startsWith(input)) {
				completions.add("history");
			}
		}
		if (args.length == 2 && (
				args[0].equalsIgnoreCase("mute")
						|| args[0].equalsIgnoreCase("unmute")
						|| args[0].equalsIgnoreCase("status")
						|| args[0].equalsIgnoreCase("history"))) {
			String input = args[1].toLowerCase();
			for (Player player : Bukkit.getOnlinePlayers()) {
				if (player.getName().toLowerCase().startsWith(input)) {
					completions.add(player.getName());
				}
			}
		}
		if (args.length == 3 && args[0].equalsIgnoreCase("mute")) {
			String input = args[2].toLowerCase();
			String[] suggestions = {"10s", "5m", "1h", "7d", "permanent"};
			for (String suggestion : suggestions) {
				if (suggestion.startsWith(input)) {
					completions.add(suggestion);
				}
			}
		}
		return completions;
	}
}