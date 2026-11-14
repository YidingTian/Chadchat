package basementhost.randomchad.lang;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
		saveLangFileIfNotExists("zh_cn.yml");
		saveLangFileIfNotExists("en_us.yml");
		saveLangFileIfNotExists("fr_fr.yml");
		saveLangFileIfNotExists("de_de.yml");
		String language = plugin.getConfig().getString("language", "en_us");
		String fileName = language + ".yml";
		File langFile = new File(langFolder, fileName);
		if (!langFile.exists()) {
			plugin.getLogger().warning("语言文件 " + fileName + " 不存在，已回退到 en_us.yml");
			langFile = new File(langFolder, "en_us.yml");
		}
		languageConfig = YamlConfiguration.loadConfiguration(langFile);
		// Keep custom language files; use bundled English only for missing messages.
		try (InputStream input = plugin.getResource("lang/en_us.yml")) {
			if (input != null) {
				languageConfig.setDefaults(YamlConfiguration.loadConfiguration(
						new InputStreamReader(input, StandardCharsets.UTF_8)
				));
			}
		} catch (IOException e) {
			plugin.getLogger().warning("Could not load fallback language messages: " + e.getMessage());
		}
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
		return getMessage(path).replace(placeholder, value);
	}
	public String getMessage(String path, Map<String, String> placeholders) {
		String message = getMessage(path);
		for (Map.Entry<String, String> entry : placeholders.entrySet()) {
			message = message.replace(entry.getKey(), entry.getValue());
		}
		return message;
	}
}
