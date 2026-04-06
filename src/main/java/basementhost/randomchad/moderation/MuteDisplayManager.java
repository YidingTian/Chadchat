package basementhost.randomchad.moderation;

import basementhost.randomchad.ChadchatPlugin;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
// Public shame
// Display player tag for being muted or not
public class MuteDisplayManager {
	private final ChadchatPlugin plugin;
	public MuteDisplayManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	public void updatePlayerDisplay(Player player) {
		FileConfiguration config = plugin.getConfig();
		boolean prefixEnabled = config.getBoolean("mute.name-prefix.enabled");
		String mode = config.getString("mute.name-prefix.mode", "direct");
		if (!prefixEnabled) {
			resetPlayerDisplay(player);
			return;
		}
		if (mode.equalsIgnoreCase("placeholder")) {
			resetPlayerDisplay(player);
			return;
		}
		String prefixText = config.getString("mute.name-prefix.text", "[muted] ");
		boolean muted = plugin.getMuteManager().isMuted(player.getUniqueId());
		if (muted) {
			player.playerListName(Component.text(prefixText + player.getName()));
		} else {
			resetPlayerDisplay(player);
		}
	}
	public void resetPlayerDisplay(Player player) {
		player.playerListName(Component.text(player.getName()));
	}
	public void refreshAllOnlinePlayers() {
		for (Player player : plugin.getServer().getOnlinePlayers()) {
			updatePlayerDisplay(player);
		}
	}
	public String getMutePrefix(Player player) {
		FileConfiguration config = plugin.getConfig();
		boolean prefixEnabled = config.getBoolean("mute.name-prefix.enabled");
		if (!prefixEnabled) {
			return "";
		}
		boolean muted = plugin.getMuteManager().isMuted(player.getUniqueId());
		if (!muted) {
			return "";
		}
		return config.getString("mute.name-prefix.text", "[muted] ");
	}
}