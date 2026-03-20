package basementhost.randomchad;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class WhitelistManager {
	private final ChadchatPlugin plugin;
	private File file;
	private FileConfiguration config;

	public WhitelistManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	public void load() {
		file = new File(plugin.getDataFolder(), "whitelist.yml");

		if (!file.exists()) {
			plugin.saveResource("whitelist.yml", false);
		}

		config = YamlConfiguration.loadConfiguration(file);
	}

	public void reload() {
		load();
	}

	public boolean isEnabled() {
		return config != null && config.getBoolean("enabled", true);
	}

	public boolean isWhitelisted(Player player, String content) {
		if (!isEnabled()) {
			return false;
		}

		if (player == null) {
			return false;
		}

		if (isPlayerWhitelisted(player)) {
			debugWhitelistMatch(player, "player-name", content);
			return true;
		}

		if (isPermissionWhitelisted(player)) {
			debugWhitelistMatch(player, "permission", content);
			return true;
		}

		if (content == null || content.isBlank()) {
			return false;
		}

		String normalizedContent = normalizeText(content);

		if (matchesExactPhrase(normalizedContent)) {
			debugWhitelistMatch(player, "exact-phrase", content);
			return true;
		}

		if (matchesExactLink(normalizedContent)) {
			debugWhitelistMatch(player, "exact-link", content);
			return true;
		}

		return false;
	}

	public boolean isCommandWhitelisted(Player player, String commandLabel) {
		if (!isEnabled()) {
			return false;
		}

		if (commandLabel == null || commandLabel.isBlank()) {
			return false;
		}

		if (!config.getBoolean("commands.enabled", false)) {
			return false;
		}

		List<String> commandList = config.getStringList("commands.list");
		String normalizedCommand = normalizeText(commandLabel);

		for (String entry : commandList) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			String normalizedEntry = normalizeText(entry);
			if (normalizedEntry.startsWith("/")) {
				normalizedEntry = normalizedEntry.substring(1);
			}

			if (normalizedCommand.equals(normalizedEntry)) {
				debugCommandWhitelistMatch(player, commandLabel);
				return true;
			}
		}

		return false;
	}

	private boolean isPlayerWhitelisted(Player player) {
		List<String> playerNames = config.getStringList("player-names");
		String playerName = player.getName();

		for (String entry : playerNames) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			if (playerName.equalsIgnoreCase(entry.trim())) {
				return true;
			}
		}

		return false;
	}

	private boolean isPermissionWhitelisted(Player player) {
		List<String> permissions = config.getStringList("permissions");

		for (String permission : permissions) {
			if (permission == null || permission.isBlank()) {
				continue;
			}

			if (player.hasPermission(permission.trim())) {
				return true;
			}
		}

		return false;
	}

	private boolean matchesExactPhrase(String normalizedContent) {
		List<String> exactPhrases = getNormalizedList(config.getStringList("exact-phrases"));

		for (String phrase : exactPhrases) {
			if (normalizedContent.equals(phrase)) {
				return true;
			}
		}

		return false;
	}

	private boolean matchesExactLink(String normalizedContent) {
		List<String> exactLinks = getNormalizedList(config.getStringList("exact-links"));
		String normalizedMessageLink = normalizeLink(normalizedContent);

		for (String entry : exactLinks) {
			String normalizedEntryLink = normalizeLink(entry);
			if (normalizedMessageLink.equals(normalizedEntryLink)) {
				return true;
			}
		}

		return false;
	}

	private List<String> getNormalizedList(List<String> source) {
		List<String> result = new ArrayList<>();

		for (String entry : source) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			result.add(normalizeText(entry));
		}

		return result;
	}

	private String normalizeText(String text) {
		return text == null ? "" : text.trim().toLowerCase();
	}

	private String normalizeLink(String text) {
		String result = normalizeText(text);

		if (result.startsWith("http://")) {
			result = result.substring("http://".length());
		} else if (result.startsWith("https://")) {
			result = result.substring("https://".length());
		}

		while (result.endsWith("/")) {
			result = result.substring(0, result.length() - 1);
		}

		return result;
	}

	private void debugWhitelistMatch(Player player, String type, String content) {
		if (!plugin.isDebugSectionEnabled("whitelist")) {
			return;
		}

		String safeContent = content == null ? "" : content;
		plugin.getLogger().info(
				"[Chadchat] Whitelist matched: player=" + player.getName()
						+ ", type=" + type
						+ ", content=\"" + safeContent + "\""
		);
	}

	private void debugCommandWhitelistMatch(Player player, String commandLabel) {
		if (!plugin.isDebugSectionEnabled("command-whitelist")) {
			return;
		}

		String playerName = player == null ? "UNKNOWN" : player.getName();
		String safeCommand = commandLabel == null ? "" : commandLabel;
		plugin.getLogger().info(
				"[Chadchat] Command whitelist matched: player=" + playerName
						+ ", command=" + safeCommand
		);
	}
}