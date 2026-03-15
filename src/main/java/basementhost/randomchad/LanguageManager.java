package basementhost.randomchad;

import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
public class LanguageManager {
	private final ChadchatPlugin plugin;
	private YamlConfiguration languageConfig;
	public LanguageManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	public void loadLanguage() {
		File langFolder = new File(plugin.getDataFolder(), "lang");
		if (!langFolder.exists()) {
			langFolder.mkdirs();
		}
		saveLangFileIfNotExists("cn.yml");
		saveLangFileIfNotExists("en.yml");
		String language = plugin.getConfig().getString("language", "cn");
		String fileName = language + ".yml";
		File langFile = new File(langFolder, fileName);
		if (!langFile.exists()) {
			plugin.getLogger().warning("语言文件 " + fileName + " 不存在，已回退到 en.yml");
			langFile = new File(langFolder, "en.yml");
		}
		languageConfig = YamlConfiguration.loadConfiguration(langFile);
	}
	private void saveLangFileIfNotExists(String fileName) {
		File langFile = new File(plugin.getDataFolder(), "lang/" + fileName);
		if (!langFile.exists()) {
			plugin.saveResource("lang/" + fileName, false);
		}
	}
	public String getMessage(String path) {
		if (languageConfig == null) {
			return "Missing language config";
		}
		return languageConfig.getString(path, "Missing message: " + path);
	}
	public String getMessage(String path, String placeholder, String value) {
		String message = getMessage(path);
		return message.replace(placeholder, value);
	}
}