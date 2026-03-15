package basementhost.randomchad;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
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
		}
		return completions;
	}
}