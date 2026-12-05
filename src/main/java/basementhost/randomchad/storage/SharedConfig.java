package basementhost.randomchad.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SharedConfig {
	private static final int MAX_PAYLOAD = 262_144;
	private static final List<String> PATHS = List.of(
			"chat", "chat-limits", "tracked-commands", "moderation", "staff-review", "ignore-system",
			"translation.default-language", "translation.supported-languages", "translation.quota"
	);
	private final YamlConfiguration defaults;

	public SharedConfig(YamlConfiguration defaults) {
		this.defaults = defaults;
	}

	public String capture(YamlConfiguration local) {
		YamlConfiguration snapshot = new YamlConfiguration();
		for (String path : PATHS) {
			checkLocalParents(local, path);
			write(snapshot, path, read(path, local.get(path), defaults.get(path), false));
		}
		validateRelationships(snapshot);
		String payload = snapshot.saveToString();
		checkSize(payload);
		return payload;
	}

	public YamlConfiguration decode(String payload) {
		checkSize(payload);
		YamlConfiguration raw = parse(payload);
		YamlConfiguration clean = new YamlConfiguration();
		for (String path : PATHS) {
			write(clean, path, read(path, raw.get(path), defaults.get(path), true));
		}
		require(raw.getKeys(true).equals(clean.getKeys(true)), "unexpected or missing configuration keys");
		validateRelationships(clean);
		return clean;
	}

	public YamlConfiguration overlay(YamlConfiguration local, YamlConfiguration snapshot) {
		YamlConfiguration merged = parse(local.saveToString());
		for (String path : PATHS) {
			if (path.startsWith("translation.") && !merged.isConfigurationSection("translation")) {
				merged.set("translation", null);
				merged.createSection("translation");
			}
			merged.set(path, null);
			if (snapshot.isConfigurationSection(path)) {
				merged.createSection(path, values(snapshot.getConfigurationSection(path)));
			} else {
				merged.set(path, snapshot.get(path));
			}
		}
		// Local defaults are useful for unrelated keys, but removed shared map entries must stay removed.
		YamlConfiguration effectiveDefaults = parse(defaults.saveToString());
		for (String path : PATHS) {
			effectiveDefaults.set(path, null);
		}
		merged.setDefaults(effectiveDefaults);
		return merged;
	}

	@SuppressWarnings("unchecked")
	private static void write(YamlConfiguration target, String path, Object value) {
		if (value instanceof Map<?, ?>) {
			target.createSection(path, (Map<String, Object>) value);
		} else {
			target.set(path, value);
		}
	}

	private static Map<String, Object> values(ConfigurationSection section) {
		Map<String, Object> map = new java.util.LinkedHashMap<>();
		for (String key : section.getKeys(false)) {
			Object child = section.get(key);
			map.put(key, child instanceof ConfigurationSection nested ? values(nested) : child);
		}
		return map;
	}

	public static YamlConfiguration parse(String text) {
		YamlConfiguration config = new YamlConfiguration();
		try {
			config.loadFromString(text);
		} catch (InvalidConfigurationException e) {
			throw new IllegalArgumentException("Invalid YAML");
		}
		return config;
	}

	private Object read(String path, Object value, Object template, boolean complete) {
		if (value == null && !complete) {
			value = template;
		}
		if (template instanceof ConfigurationSection section) {
			require(value instanceof ConfigurationSection, path);
			return readSection(path, (ConfigurationSection) value, section, complete);
		}
		if (template instanceof List<?>) {
			require(value instanceof List<?> list && list.size() <= 128, path);
			return readList(path, (List<?>) value);
		}
		if (template instanceof Integer) {
			if (path.endsWith(".priority")) {
				return integer(value, -1_000_000, 1_000_000, path);
			}
			int minimum = path.endsWith("-seconds") || path.endsWith(".amount") && path.contains("strike-decay")
					? 1 : 0;
			int maximum = path.endsWith("-seconds") ? 31_536_000 : 1_000_000_000;
			return integer(value, minimum, maximum, path);
		}
		if (template instanceof String) {
			String text = string(value, path);
			switch (path) {
				case "chat.format" -> require(text.contains("{message}"), path);
				case "translation.default-language" -> require(text.matches("[A-Za-z0-9_-]{1,35}"), path);
				case "moderation.auto-mute.strike-after-mute.mode" ->
						require(Set.of("reset", "set", "keep").contains(text.toLowerCase(java.util.Locale.ROOT)), path);
				case "ignore-system.blocked-message-display.mode" ->
						require(Set.of("hidden", "placeholder").contains(text.toLowerCase(java.util.Locale.ROOT)), path);
				default -> { }
			}
			return text;
		}
		require(template instanceof Boolean && value instanceof Boolean, path);
		return value;
	}

	private Map<String, Object> readSection(String path, ConfigurationSection section,
											ConfigurationSection template, boolean complete) {
		Map<String, Object> checked = new java.util.LinkedHashMap<>();
		if (path.equals("translation.quota.groups") || path.equals("tracked-commands.content-start-index")) {
			require(section.getKeys(false).size() <= 128, path);
			for (String key : section.getKeys(false)) {
				require(key.matches("[A-Za-z0-9_:-]{1,64}"), path);
				Object sample = path.equals("translation.quota.groups") ? template.get("default") : 0;
				checked.put(key, read(path + "." + key, section.get(key), sample, complete));
			}
		} else {
			for (String key : template.getKeys(false)) {
				checked.put(key, read(path + "." + key, section.get(key), template.get(key), complete));
			}
		}
		return checked;
	}

	private List<?> readList(String path, List<?> list) {
		return switch (path) {
			case "chat.group-formats.formats" -> list.stream().map(item -> {
				Map<?, ?> map = mapping(item, Set.of("permission", "format"), path);
				String permission = string(map.get("permission"), path + ".permission");
				String format = string(map.get("format"), path + ".format");
				require(!permission.isBlank() && format.contains("{message}"), path);
				return new java.util.TreeMap<>(Map.of("permission", permission, "format", format));
			}).toList();
			case "moderation.auto-mute.stages" -> {
				Set<Integer> thresholds = new HashSet<>();
				yield list.stream().map(item -> {
					Map<?, ?> map = mapping(item, Set.of("threshold", "duration-seconds", "reason"), path);
					int threshold = integer(map.get("threshold"), 1, 1_000_000, path + ".threshold");
					int duration = integer(map.get("duration-seconds"), 1, 31_536_000, path + ".duration-seconds");
					require(thresholds.add(threshold), path + " duplicate threshold");
					return map.containsKey("reason")
							? new java.util.TreeMap<>(Map.of("threshold", threshold, "duration-seconds", duration,
									"reason", string(map.get("reason"), path + ".reason")))
							: new java.util.TreeMap<>(Map.of("threshold", threshold, "duration-seconds", duration));
				}).toList();
			}
			case "tracked-commands.list", "translation.supported-languages" -> list.stream().map(item -> {
				String text = string(item, path);
				require(text.matches("[A-Za-z0-9_:-]{1,64}"), path);
				return text;
			}).toList();
			default -> throw new IllegalArgumentException("Unknown shared list " + path);
		};
	}

	private static void checkLocalParents(YamlConfiguration local, String path) {
		int separator = path.indexOf('.');
		if (separator > 0) {
			String parent = path.substring(0, separator);
			require(!local.contains(parent, true) || local.isConfigurationSection(parent), parent);
		}
	}

	private static void validateRelationships(YamlConfiguration config) {
		String language = config.getString("translation.default-language");
		require(config.getStringList("translation.supported-languages").stream().anyMatch(language::equalsIgnoreCase),
				"translation.default-language must appear in translation.supported-languages");
	}

	private static Map<?, ?> mapping(Object value, Set<String> allowed, String path) {
		require(value instanceof Map<?, ?> map && allowed.containsAll(map.keySet()), path);
		return (Map<?, ?>) value;
	}

	private static String string(Object value, String path) {
		require(value instanceof String text && text.length() <= 4096, path);
		return (String) value;
	}

	private static int integer(Object value, int minimum, int maximum, String path) {
		require(value instanceof Integer number && number >= minimum && number <= maximum, path);
		return (Integer) value;
	}

	private static void checkSize(String payload) {
		require(payload != null && payload.length() <= MAX_PAYLOAD, "snapshot size");
	}

	private static void require(boolean valid, String path) {
		if (!valid) {
			throw new IllegalArgumentException("Invalid shared configuration: " + path);
		}
	}
}
