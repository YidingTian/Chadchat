package basementhost.randomchad.listener;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
// Just to refresh player tag when the are online
public class PlayerJoinListener implements Listener {
	private final ChadchatPlugin plugin;
	public PlayerJoinListener(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	@EventHandler
	public void onPlayerJoin(PlayerJoinEvent event) {
		plugin.getMuteDisplayManager().updatePlayerDisplay(event.getPlayer());
	}
}