package basementhost.randomchad;
// Listen for players to sending commands
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import java.util.List;
import java.util.Map;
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
		String fullCommand = event.getMessage();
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
		if (!player.hasPermission("chadchat.bypass.mute")) {
			if (plugin.getMuteManager().isMuted(player.getUniqueId())) {
				event.setCancelled(true);
				String reason = plugin.getMuteManager().getReason(player.getUniqueId());
				if (plugin.getMuteManager().isPermanentlyMuted(player.getUniqueId())) {
					if (reason != null && !reason.isEmpty()) {
						player.sendMessage(Component.text(
								plugin.getLanguageManager().getMessage("messages.muted-permanent-with-reason", Map.of(
										"{reason}", reason
								))
						));
					} else {
						player.sendMessage(Component.text(
								plugin.getLanguageManager().getMessage("messages.muted-permanent")
						));
					}
				} else {
					String remainingTime = TimeUtil.formatRemainingTime(
							plugin.getMuteManager().getRemainingMuteMillis(player.getUniqueId())
					);
					if (reason != null && !reason.isEmpty()) {
						player.sendMessage(Component.text(
								plugin.getLanguageManager().getMessage("messages.muted-temporary-with-reason", Map.of(
										"{time}", remainingTime,
										"{reason}", reason
								))
						));
					} else {
						player.sendMessage(Component.text(
								plugin.getLanguageManager().getMessage(
										"messages.muted-temporary",
										"{time}",
										remainingTime
								)
						));
					}
				}
				return;
			}
		}
		if (player.hasPermission("chadchat.bypass.rate-limit")) {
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