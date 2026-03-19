package basementhost.randomchad;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class WordListManager {

	private final ChadchatPlugin plugin;
	private final File wordListsFolder;

	private final Map<ModerationCategory, Set<String>> wordsByCategory = new EnumMap<>(ModerationCategory.class);

	public WordListManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		this.wordListsFolder = new File(plugin.getDataFolder(), "wordlists");
	}

	public void load() {
		createWordListsFolder();
		createDefaultFile("wordlists/profanity.yml");
		createDefaultFile("wordlists/advertisement.yml");
		createDefaultFile("wordlists/politics.yml");

		wordsByCategory.clear();
		for (ModerationCategory category : ModerationCategory.values()) {
			wordsByCategory.put(category, new HashSet<>());
		}

		File[] files = wordListsFolder.listFiles((dir, name) -> name.toLowerCase().endsWith(".yml"));
		if (files == null) {
			plugin.getLogger().warning("No word list files found in " + wordListsFolder.getPath());
			return;
		}

		for (File file : files) {
			loadSingleFile(file);
		}

		for (ModerationCategory category : ModerationCategory.values()) {
			if (category == ModerationCategory.SAFE) {
				continue;
			}
			plugin.getLogger().info("Loaded " + category + " words: " + wordsByCategory.get(category).size());
		}
	}

	public Set<String> getWords(ModerationCategory category) {
		return Collections.unmodifiableSet(wordsByCategory.getOrDefault(category, Collections.emptySet()));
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

	private void loadSingleFile(File file) {
		FileConfiguration config = YamlConfiguration.loadConfiguration(file);

		String categoryName = config.getString("category", "").trim().toUpperCase();
		if (categoryName.isEmpty()) {
			plugin.getLogger().warning("Word list file missing category: " + file.getName());
			return;
		}

		ModerationCategory category;
		try {
			category = ModerationCategory.valueOf(categoryName);
		} catch (IllegalArgumentException e) {
			plugin.getLogger().warning("Invalid category in word list file " + file.getName() + ": " + categoryName);
			return;
		}

		if (category == ModerationCategory.SAFE) {
			plugin.getLogger().warning("SAFE category is not allowed in word list file: " + file.getName());
			return;
		}

		List<String> words = config.getStringList("words");
		Set<String> targetSet = wordsByCategory.get(category);

		int loadedCount = 0;
		for (String word : words) {
			if (word != null && !word.trim().isEmpty()) {
				if (targetSet.add(word.trim().toLowerCase())) {
					loadedCount++;
				}
			}
		}

		plugin.getLogger().info("Loaded " + loadedCount + " words from " + file.getName() + " into " + category);
	}
}