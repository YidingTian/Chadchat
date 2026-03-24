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
	private final ChadchatPlugin plugin;

	public ChadchatTabCompleter(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		List<String> completions = new ArrayList<>();

		if (args.length == 1) {
			String input = args[0].toLowerCase();

			if ("ignore".startsWith(input)) {
				completions.add("ignore");
			}
			if ("block".startsWith(input)) {
				completions.add("block");
			}
			if ("unignore".startsWith(input)) {
				completions.add("unignore");
			}
			if ("unblock".startsWith(input)) {
				completions.add("unblock");
			}
			if ("ignorelist".startsWith(input)) {
				completions.add("ignorelist");
			}

			if (sender.hasPermission("chadchat.admin")) {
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

			if (hasAnyTranslatePermission(sender)) {
				if ("translate".startsWith(input)) {
					completions.add("translate");
				}
			}

			return completions;
		}

		if (isIgnorePlayerArgumentCommand(args[0])) {
			if (args.length == 2) {
				String input = args[1].toLowerCase();
				for (Player player : Bukkit.getOnlinePlayers()) {
					if (player.getName().toLowerCase().startsWith(input)) {
						completions.add(player.getName());
					}
				}
			}
			return completions;
		}

		if (args[0].equalsIgnoreCase("ignorelist")) {
			return completions;
		}

		if (args[0].equalsIgnoreCase("translate")) {
			if (!hasAnyTranslatePermission(sender)) {
				return completions;
			}

			if (args.length == 2) {
				String input = args[1].toLowerCase();

				if (canUseTranslateLanguage(sender) && "language".startsWith(input)) {
					completions.add("language");
				}
				if (canUseTranslateView(sender) && "view".startsWith(input)) {
					completions.add("view");
				}
				if (canUseTranslateQuota(sender) && "quota".startsWith(input)) {
					completions.add("quota");
				}
				if (canUseTranslateInfo(sender) && "info".startsWith(input)) {
					completions.add("info");
				}

				return completions;
			}

			if (args.length == 3 && args[1].equalsIgnoreCase("language")) {
				if (!canUseTranslateLanguage(sender)) {
					return completions;
				}

				String input = args[2].toLowerCase();
				for (String languageCode : plugin.getConfig().getStringList("translation.supported-languages")) {
					if (languageCode.toLowerCase().startsWith(input)) {
						completions.add(languageCode);
					}
				}
				return completions;
			}

			if (args.length == 3 && args[1].equalsIgnoreCase("view")) {
				if (!canUseTranslateView(sender)) {
					return completions;
				}

				// 暂时不自动补 message_id
				return completions;
			}
		}

		if (!sender.hasPermission("chadchat.admin")) {
			return completions;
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

	private boolean isIgnorePlayerArgumentCommand(String subcommand) {
		return subcommand.equalsIgnoreCase("ignore")
				|| subcommand.equalsIgnoreCase("block")
				|| subcommand.equalsIgnoreCase("unignore")
				|| subcommand.equalsIgnoreCase("unblock");
	}

	private boolean hasAnyTranslatePermission(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.language")
				|| sender.hasPermission("chadchat.translate.view")
				|| sender.hasPermission("chadchat.translate.quota")
				|| sender.hasPermission("chadchat.translate.info");
	}

	private boolean canUseTranslateLanguage(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.language");
	}

	private boolean canUseTranslateView(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.view");
	}

	private boolean canUseTranslateQuota(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.quota");
	}

	private boolean canUseTranslateInfo(CommandSender sender) {
		return sender.hasPermission("chadchat.translate")
				|| sender.hasPermission("chadchat.translate.info");
	}
}