package basementhost.randomchad.moderation;
import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
public class HistoryManager {
	private final ChadchatPlugin plugin;
	private File historyFile;
	private FileConfiguration historyConfig;
	public HistoryManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		loadHistoryFile();
	}
	private void loadHistoryFile() {
		if (!plugin.getDataFolder().exists()) {
			plugin.getDataFolder().mkdirs();
		}
		historyFile = new File(plugin.getDataFolder(), "history.yml");
		if (!historyFile.exists()) {
			try {
				historyFile.createNewFile();
			} catch (IOException e) {
				plugin.getLogger().severe("无法创建 history.yml 文件！");
				e.printStackTrace();
			}
		}
		historyConfig = YamlConfiguration.loadConfiguration(historyFile);
	}
	public void reloadHistoryFile() {
		historyConfig = YamlConfiguration.loadConfiguration(historyFile);
	}
	public void saveHistoryFile() {
		try {
			historyConfig.save(historyFile);
		} catch (IOException e) {
			plugin.getLogger().severe("无法保存 history.yml 文件！");
			e.printStackTrace();
		}
	}
	public void addHistory(String action, String targetName, UUID targetUuid, String duration, String reason, String operator) {
		List<Map<?, ?>> rawList = historyConfig.getMapList("history");
		List<Map<String, Object>> historyList = new ArrayList<>();
		for (Map<?, ?> entry : rawList) {
			Map<String, Object> converted = new LinkedHashMap<>();
			for (Map.Entry<?, ?> mapEntry : entry.entrySet()) {
				converted.put(String.valueOf(mapEntry.getKey()), mapEntry.getValue());
			}
			historyList.add(converted);
		}
		Map<String, Object> newEntry = new LinkedHashMap<>();
		newEntry.put("time", getCurrentTimeString());
		newEntry.put("action", action);
		newEntry.put("targetName", targetName);
		newEntry.put("targetUuid", targetUuid.toString());
		newEntry.put("duration", duration);
		newEntry.put("reason", reason);
		newEntry.put("operator", operator);
		historyList.add(newEntry);
		historyConfig.set("history", historyList);
		saveHistoryFile();
	}

	private String getCurrentTimeString() {
		SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		return format.format(new Date());
	}

	public List<Map<String, Object>> getHistoryByPlayerName(String playerName) {
		List<Map<?, ?>> rawList = historyConfig.getMapList("history");
		List<Map<String, Object>> result = new ArrayList<>();
		for (Map<?, ?> entry : rawList) {
			Object targetNameObj = entry.get("targetName");
			if (targetNameObj == null) {
				continue;
			}
			String targetName = String.valueOf(targetNameObj);
			if (!targetName.equalsIgnoreCase(playerName)) {
				continue;
			}
			Map<String, Object> converted = new LinkedHashMap<>();
			for (Map.Entry<?, ?> mapEntry : entry.entrySet()) {
				converted.put(String.valueOf(mapEntry.getKey()), mapEntry.getValue());
			}
			result.add(converted);
		}
		return result;
	}
	public int getHistoryCountByPlayerName(String playerName) {
		return getHistoryByPlayerName(playerName).size();
	}
	public Map<String, Object> getLastHistoryByPlayerName(String playerName) {
		List<Map<String, Object>> historyList = getHistoryByPlayerName(playerName);
		if (historyList.isEmpty()) {
			return null;
		}
		return historyList.get(historyList.size() - 1);
	}
}