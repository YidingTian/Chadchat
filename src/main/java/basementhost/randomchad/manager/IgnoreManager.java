package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class IgnoreManager {

	private final ChadchatPlugin plugin;
	private final Map<UUID, Set<UUID>> ignoredTargetsByOwner = new HashMap<>();

	private File file;
	private YamlConfiguration config;

	public IgnoreManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	public synchronized void load() {
		if (!plugin.getDataFolder().exists()) {
			plugin.getDataFolder().mkdirs();
		}

		file = new File(plugin.getDataFolder(), "ignores.yml");
		if (!file.exists()) {
			try {
				file.createNewFile();
			} catch (IOException e) {
				throw new RuntimeException("Failed to create ignores.yml", e);
			}
		}

		config = YamlConfiguration.loadConfiguration(file);
		ignoredTargetsByOwner.clear();

		ConfigurationSection root = config.getConfigurationSection("ignores");
		if (root == null) {
			return;
		}

		for (String ownerKey : root.getKeys(false)) {
			UUID ownerUuid = parseUuid(ownerKey);
			if (ownerUuid == null) {
				continue;
			}

			java.util.List<String> rawList = root.getStringList(ownerKey);
			Set<UUID> ignoredSet = new HashSet<>();

			for (String targetKey : rawList) {
				UUID targetUuid = parseUuid(targetKey);
				if (targetUuid == null) {
					continue;
				}

				if (ownerUuid.equals(targetUuid)) {
					continue;
				}

				ignoredSet.add(targetUuid);
			}

			if (!ignoredSet.isEmpty()) {
				ignoredTargetsByOwner.put(ownerUuid, ignoredSet);
			}
		}
	}

	public synchronized void save() {
		if (config == null) {
			config = new YamlConfiguration();
		}

		config.set("ignores", null);

		for (Map.Entry<UUID, Set<UUID>> entry : ignoredTargetsByOwner.entrySet()) {
			UUID ownerUuid = entry.getKey();
			Set<UUID> ignoredSet = entry.getValue();

			if (ownerUuid == null || ignoredSet == null || ignoredSet.isEmpty()) {
				continue;
			}

			java.util.List<String> serializedTargets = new java.util.ArrayList<>();
			for (UUID targetUuid : ignoredSet) {
				if (targetUuid != null && !ownerUuid.equals(targetUuid)) {
					serializedTargets.add(targetUuid.toString());
				}
			}

			if (!serializedTargets.isEmpty()) {
				config.set("ignores." + ownerUuid, serializedTargets);
			}
		}

		try {
			config.save(file);
		} catch (IOException e) {
			throw new RuntimeException("Failed to save ignores.yml", e);
		}
	}

	public synchronized void reload() {
		load();
	}

	public synchronized boolean ignorePlayer(UUID ownerUuid, UUID targetUuid) {
		if (ownerUuid == null || targetUuid == null) {
			return false;
		}

		if (ownerUuid.equals(targetUuid)) {
			return false;
		}

		Set<UUID> ignoredSet = ignoredTargetsByOwner.computeIfAbsent(ownerUuid, key -> new HashSet<>());
		boolean added = ignoredSet.add(targetUuid);

		if (added) {
			save();
		}

		return added;
	}

	public synchronized boolean unignorePlayer(UUID ownerUuid, UUID targetUuid) {
		if (ownerUuid == null || targetUuid == null) {
			return false;
		}

		Set<UUID> ignoredSet = ignoredTargetsByOwner.get(ownerUuid);
		if (ignoredSet == null || ignoredSet.isEmpty()) {
			return false;
		}

		boolean removed = ignoredSet.remove(targetUuid);

		if (ignoredSet.isEmpty()) {
			ignoredTargetsByOwner.remove(ownerUuid);
		}

		if (removed) {
			save();
		}

		return removed;
	}

	public synchronized Map<UUID, Set<UUID>> legacyIgnores() {
		Map<UUID, Set<UUID>> copy = new HashMap<>();
		ignoredTargetsByOwner.forEach((uuid, targets) -> copy.put(uuid, Set.copyOf(targets)));
		return Map.copyOf(copy);
	}

	public synchronized boolean isIgnoring(UUID ownerUuid, UUID targetUuid) {
		if (ownerUuid == null || targetUuid == null) {
			return false;
		}

		return getIgnoredPlayers(ownerUuid).contains(targetUuid);
	}

	public synchronized Set<UUID> getIgnoredPlayers(UUID ownerUuid) {
		if (ownerUuid == null) {
			return Collections.emptySet();
		}

		var snapshot = plugin.getSharedModeration();
		if (snapshot != null) {
			return snapshot.ignores().getOrDefault(ownerUuid, Set.of());
		}
		Set<UUID> ignoredSet = ignoredTargetsByOwner.get(ownerUuid);
		if (ignoredSet == null || ignoredSet.isEmpty()) {
			return Collections.emptySet();
		}

		return new HashSet<>(ignoredSet);
	}

	public synchronized int getIgnoredCount(UUID ownerUuid) {
		return getIgnoredPlayers(ownerUuid).size();
	}

	private UUID parseUuid(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}

		try {
			return UUID.fromString(raw.trim());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}