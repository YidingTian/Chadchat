package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.ModerationCategory;
import basementhost.randomchad.model.WordEntry;
import basementhost.randomchad.storage.ManagedConfig;
import basementhost.randomchad.util.TextNormalizer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class WordListManager {

	private final ChadchatPlugin plugin;
	private final File wordListsFolder;
	private final TextNormalizer textNormalizer = new TextNormalizer();

	private final Map<ModerationCategory, Set<WordEntry>> entriesByCategory = new EnumMap<>(ModerationCategory.class);
	private volatile Map<ModerationCategory, Set<WordEntry>> managedEntries;
	private List<ManagedConfig.WordList> managedSource;

	public WordListManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		this.wordListsFolder = new File(plugin.getDataFolder(), "wordlists");
	}

	public void load() {
		createWordListsFolder();
		createDefaultFile("wordlists/profanity.yml");
		createDefaultFile("wordlists/advertisement.yml");
		createDefaultFile("wordlists/politics.yml");

		entriesByCategory.clear();
		for (ModerationCategory category : ModerationCategory.values()) {
			entriesByCategory.put(category, new HashSet<>());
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
			plugin.getLogger().info("Loaded " + category + " word entries: " + entriesByCategory.get(category).size());
		}
	}

	public Set<WordEntry> getEntries(ModerationCategory category) {
		Map<ModerationCategory, Set<WordEntry>> managed = managedEntries;
		return managed == null ? Collections.unmodifiableSet(entriesByCategory.getOrDefault(category, Set.of()))
				: managed.getOrDefault(category, Set.of());
	}

	public void useManaged(List<ManagedConfig.WordList> wordLists) {
		if (Objects.equals(managedSource, wordLists)) {
			return;
		}
		Map<ModerationCategory, Set<WordEntry>> loaded = null;
		if (wordLists != null) {
			loaded = new EnumMap<>(ModerationCategory.class);
			for (ManagedConfig.WordList wordList : wordLists) {
				ModerationCategory category = ModerationCategory.valueOf(wordList.category());
				Set<WordEntry> entries = loaded.computeIfAbsent(category, ignored -> new HashSet<>());
				for (String word : wordList.words()) {
					addEntry(entries, word, category, wordList.language(), "ChadChatVelocity");
				}
			}
			loaded.replaceAll((category, entries) -> Set.copyOf(entries));
		}
		managedEntries = loaded == null ? null : Map.copyOf(loaded);
		managedSource = wordLists;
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

		String language = config.getString("language", "generic");
		if (language == null || language.isBlank()) {
			language = "generic";
		}
		language = language.trim().toLowerCase();

		List<String> words = config.getStringList("words");
		Set<WordEntry> targetSet = entriesByCategory.get(category);

		int loadedCount = 0;
		for (String word : words) {
			if (addEntry(targetSet, word, category, language, file.getName())) {
				loadedCount++;
			}
		}

		plugin.getLogger().info(
				"Loaded " + loadedCount
						+ " word entries from " + file.getName()
						+ " into " + category
						+ " (language=" + language + ")"
		);
	}
	private boolean addEntry(Set<WordEntry> entries, String word, ModerationCategory category,
							 String language, String source) {
		if (word == null || word.trim().isEmpty()) {
			return false;
		}
		String original = word.trim();
		String spaced = textNormalizer.normalizeKeepingSpaces(original);
		String compact = textNormalizer.normalize(original);
		if (spaced.isEmpty() && compact.isEmpty()) {
			return false;
		}
		return entries.add(new WordEntry(original, spaced, compact, category, language, source));
	}

}