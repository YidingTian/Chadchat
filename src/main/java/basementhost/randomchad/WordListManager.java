package basementhost.randomchad;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class WordListManager {

	private final ChadchatPlugin plugin;
	private final File wordListsFolder;

	private Set<String> profanityWords = new HashSet<>();
	private Set<String> solicitationWords = new HashSet<>();

	public WordListManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		this.wordListsFolder = new File(plugin.getDataFolder(), "wordlists");
	}

	public void load() {
		createWordListsFolder();
		createDefaultFile("wordlists/profanity.yml");
		createDefaultFile("wordlists/solicitation.yml");

		profanityWords = loadWordsFromFile("profanity.yml");
		solicitationWords = loadWordsFromFile("solicitation.yml");

		plugin.getLogger().info("Loaded profanity words: " + profanityWords.size());
		plugin.getLogger().info("Loaded solicitation words: " + solicitationWords.size());
	}

	public Set<String> getProfanityWords() {
		return Collections.unmodifiableSet(profanityWords);
	}

	public Set<String> getSolicitationWords() {
		return Collections.unmodifiableSet(solicitationWords);
	}

	private void createWordListsFolder() {
		if (!wordListsFolder.exists()) {
			wordListsFolder.mkdirs();
		}
	}

	private void createDefaultFile(String resourcePath) {
		File targetFile = new File(plugin.getDataFolder(), resourcePath);

		if (!targetFile.exists()) {
			plugin.saveResource(resourcePath, false);
		}
	}

	private Set<String> loadWordsFromFile(String fileName) {
		File file = new File(wordListsFolder, fileName);

		if (!file.exists()) {
			plugin.getLogger().warning("Word list file not found: " + fileName);
			return new HashSet<>();
		}

		FileConfiguration config = YamlConfiguration.loadConfiguration(file);
		List<String> words = config.getStringList("words");

		Set<String> result = new HashSet<>();
		for (String word : words) {
			if (word != null && !word.trim().isEmpty()) {
				result.add(word.trim().toLowerCase());
			}
		}

		return result;
	}
}