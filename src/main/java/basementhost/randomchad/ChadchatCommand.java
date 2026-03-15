package basementhost.randomchad;

import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

//handle commands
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
			sender.sendMessage(Component.text(plugin.getLanguageManager().getMessage("command.reload-success")));
			return true;
		}
		sender.sendMessage(Component.text(lang.getMessage("command.unknown-subcommand")));
		return true;
	}
}