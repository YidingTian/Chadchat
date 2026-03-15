package basementhost.randomchad;
// Listen for players to sending commands
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import java.util.List;
public class CommandListener implements Listener {
	private final ChadchatPlugin plugin;
	public CommandListener(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	@EventHandler
	public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
		Player player = event.getPlayer();
		FileConfiguration config = plugin.getConfig();
		boolean trackedCommandsEnabled = config.getBoolean("tracked-commands.enabled");
		if (!trackedCommandsEnabled) {
			return;
		}
		String fullCommand = event.getMessage(); // 例如 /msg Steve hello
		if (fullCommand.length() <= 1) {
			return;
		}
		String commandWithoutSlash = fullCommand.substring(1);
		String[] parts = commandWithoutSlash.split(" ");
		if (parts.length == 0) {
			return;
		}
		String commandLabel = parts[0].toLowerCase();
		List<String> trackedCommands = config.getStringList("tracked-commands.list");
		boolean shouldTrack = false;
		for (String trackedCommand : trackedCommands) {
			if (commandLabel.equalsIgnoreCase(trackedCommand)) {
				shouldTrack = true;
				break;
			}
		}
		if (!shouldTrack) {
			return;
		}
		int commandLength = fullCommand.length();
		CheckResult result = plugin.getChatRateLimiter().checkAndRecord(player.getUniqueId(), commandLength);
		if (!result.isAllowed()) {
			event.setCancelled(true);
			player.sendMessage(Component.text(result.getReason()));
		}
	}
}