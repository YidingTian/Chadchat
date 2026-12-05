package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.storage.PlayerModerationStore.Mute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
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
	public Map<UUID, Mute> legacyMutes() {
		Map<UUID, Mute> result = new HashMap<>();
		ConfigurationSection section = muteConfig.getConfigurationSection("players");
		if (section != null) {
			for (String key : section.getKeys(false)) {
				try {
					UUID uuid = UUID.fromString(key);
					String path = "players." + uuid;
					long until = muteConfig.getLong(path + ".mutedUntil");
					if (until == -1 || until > System.currentTimeMillis()) {
						result.put(uuid, new Mute(until, muteConfig.getString(path + ".reason", ""),
								muteConfig.getString(path + ".operator", "")));
					}
				} catch (IllegalArgumentException e) {
					plugin.getLogger().warning("Skipped invalid UUID in mutes.yml.");
				}
			}
		}
		return Map.copyOf(result);
	}

	public boolean hasMuteRecord(UUID uuid) {
		var snapshot = plugin.getSharedModeration();
		return snapshot == null ? muteConfig.contains("players." + uuid) : snapshot.mutes().containsKey(uuid);
	}
	public boolean isMuted(UUID uuid) {
		var snapshot = plugin.getSharedModeration();
		if (snapshot != null) {
			Mute mute = snapshot.mutes().get(uuid);
			return mute != null && (mute.until() == -1 || mute.until() > System.currentTimeMillis());
		}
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
		var snapshot = plugin.getSharedModeration();
		if (snapshot != null) {
			Mute mute = snapshot.mutes().get(uuid);
			return mute == null ? 0L : mute.until();
		}
		return muteConfig.getLong("players." + uuid + ".mutedUntil", 0L);
	}
	public String getReason(UUID uuid) {
		var snapshot = plugin.getSharedModeration();
		if (snapshot != null) {
			Mute mute = snapshot.mutes().get(uuid);
			return mute == null ? "" : mute.reason();
		}
		return muteConfig.getString("players." + uuid + ".reason", "");
	}
	public boolean isPermanentlyMuted(UUID uuid) {
		return getMutedUntil(uuid) == -1;
	}
	public String getOperator(UUID uuid) {
		var snapshot = plugin.getSharedModeration();
		if (snapshot != null) {
			Mute mute = snapshot.mutes().get(uuid);
			return mute == null ? "" : mute.operator();
		}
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