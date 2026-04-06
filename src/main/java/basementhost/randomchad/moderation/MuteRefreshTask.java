package basementhost.randomchad.moderation;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.scheduler.BukkitRunnable;

// Refresh Mute prefix status for each few seconds
public class MuteRefreshTask extends BukkitRunnable {
	private final ChadchatPlugin plugin;
	public MuteRefreshTask(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	@Override
	public void run() {
		plugin.getMuteDisplayManager().refreshAllOnlinePlayers();
	}
}