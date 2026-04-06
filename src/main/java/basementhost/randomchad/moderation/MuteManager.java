package basementhost.randomchad.moderation;
import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.UUID;
// Manage Mute
public class MuteManager {
	private final ChadchatPlugin plugin;
	private File muteFile;
	private FileConfiguration muteConfig;
	public MuteManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		loadMuteFile();
	}
	private void loadMuteFile() {
		if (!plugin.getDataFolder().exists()) {
			plugin.getDataFolder().mkdirs();
		}
		muteFile = new File(plugin.getDataFolder(), "mutes.yml");
		if (!muteFile.exists()) {
			try {
				muteFile.createNewFile();
			} catch (IOException e) {
				plugin.getLogger().severe("无法创建 mutes.yml 文件！");
				e.printStackTrace();
			}
		}
		muteConfig = YamlConfiguration.loadConfiguration(muteFile);
	}
	public void saveMuteFile() {
		try {
			muteConfig.save(muteFile);
		} catch (IOException e) {
			plugin.getLogger().severe("无法保存 mutes.yml 文件！");
			e.printStackTrace();
		}
	}
	public void reloadMuteFile() {
		muteConfig = YamlConfiguration.loadConfiguration(muteFile);
	}
	public void mutePlayer(UUID uuid, String playerName, long mutedUntil, String reason, String operator) {
		String path = "players." + uuid;
		muteConfig.set(path + ".name", playerName);
		muteConfig.set(path + ".mutedUntil", mutedUntil);
		muteConfig.set(path + ".reason", reason);
		muteConfig.set(path + ".operator", operator);
		saveMuteFile();
	}
	public void unmutePlayer(UUID uuid) {
		String path = "players." + uuid;
		muteConfig.set(path, null);
		saveMuteFile();
	}
	public boolean hasMuteRecord(UUID uuid) {
		return muteConfig.contains("players." + uuid);
	}
	public boolean isMuted(UUID uuid) {
		String path = "players." + uuid;
		if (!muteConfig.contains(path)) {
			return false;
		}
		long mutedUntil = muteConfig.getLong(path + ".mutedUntil");
		if (mutedUntil == -1) {
			return true;
		}
		if (System.currentTimeMillis() > mutedUntil) {
			unmutePlayer(uuid);
			return false;
		}
		return true;
	}
	public long getMutedUntil(UUID uuid) {
		return muteConfig.getLong("players." + uuid + ".mutedUntil", 0L);
	}
	public String getReason(UUID uuid) {
		return muteConfig.getString("players." + uuid + ".reason", "");
	}
	public boolean isPermanentlyMuted(UUID uuid) {
		return getMutedUntil(uuid) == -1;
	}
	public String getOperator(UUID uuid) {
		return muteConfig.getString("players." + uuid + ".operator", "");
	}
	public long getRemainingMuteMillis(UUID uuid) {
		long mutedUntil = getMutedUntil(uuid);
		if (mutedUntil == -1) {
			return -1;
		}
		long remaining = mutedUntil - System.currentTimeMillis();
		return Math.max(remaining, 0);
	}
}