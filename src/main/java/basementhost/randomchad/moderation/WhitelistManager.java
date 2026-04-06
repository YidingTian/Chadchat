package basementhost.randomchad.moderation;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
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

		String matchedPlayerName = findMatchedPlayerName(player);
		if (matchedPlayerName != null) {
			debugWhitelistMatch(
					player,
					"player-name",
					content,
					null,
					null,
					matchedPlayerName
			);
			return true;
		}

		String matchedPermission = findMatchedPermission(player);
		if (matchedPermission != null) {
			debugWhitelistMatch(
					player,
					"permission",
					content,
					null,
					null,
					matchedPermission
			);
			return true;
		}

		if (content == null || content.isBlank()) {
			return false;
		}

		String normalizedContent = normalizeText(content);

		String matchedExactPhrase = findMatchedExactPhrase(normalizedContent);
		if (matchedExactPhrase != null) {
			debugWhitelistMatch(
					player,
					"exact-phrase",
					content,
					normalizedContent,
					null,
					matchedExactPhrase
			);
			return true;
		}

		String normalizedLink = normalizeLink(normalizedContent);
		String matchedExactLink = findMatchedExactLink(normalizedLink);
		if (matchedExactLink != null) {
			debugWhitelistMatch(
					player,
					"exact-link",
					content,
					normalizedContent,
					normalizedLink,
					matchedExactLink
			);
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

		String normalizedCommand = normalizeText(commandLabel);
		String matchedCommand = findMatchedCommand(normalizedCommand);

		if (matchedCommand != null) {
			debugCommandWhitelistMatch(player, commandLabel, normalizedCommand, matchedCommand);
			return true;
		}

		return false;
	}

	private String findMatchedPlayerName(Player player) {
		List<String> playerNames = config.getStringList("player-names");
		String playerName = player.getName();

		for (String entry : playerNames) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			String trimmedEntry = entry.trim();
			if (playerName.equalsIgnoreCase(trimmedEntry)) {
				return trimmedEntry;
			}
		}

		return null;
	}

	private String findMatchedPermission(Player player) {
		List<String> permissions = config.getStringList("permissions");

		for (String permission : permissions) {
			if (permission == null || permission.isBlank()) {
				continue;
			}

			String trimmedPermission = permission.trim();
			if (player.hasPermission(trimmedPermission)) {
				return trimmedPermission;
			}
		}

		return null;
	}

	private String findMatchedExactPhrase(String normalizedContent) {
		List<String> exactPhrases = config.getStringList("exact-phrases");

		for (String phrase : exactPhrases) {
			if (phrase == null || phrase.isBlank()) {
				continue;
			}

			String normalizedPhrase = normalizeText(phrase);
			if (normalizedContent.equals(normalizedPhrase)) {
				return phrase.trim();
			}
		}

		return null;
	}

	private String findMatchedExactLink(String normalizedMessageLink) {
		List<String> exactLinks = config.getStringList("exact-links");

		for (String entry : exactLinks) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			String normalizedEntryLink = normalizeLink(entry);
			if (normalizedMessageLink.equals(normalizedEntryLink)) {
				return entry.trim();
			}
		}

		return null;
	}

	private String findMatchedCommand(String normalizedCommand) {
		List<String> commandList = config.getStringList("commands.list");

		for (String entry : commandList) {
			if (entry == null || entry.isBlank()) {
				continue;
			}

			String normalizedEntry = normalizeText(entry);
			if (normalizedEntry.startsWith("/")) {
				normalizedEntry = normalizedEntry.substring(1);
			}

			if (normalizedCommand.equals(normalizedEntry)) {
				return entry.trim();
			}
		}

		return null;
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

	private void debugWhitelistMatch(
			Player player,
			String type,
			String originalContent,
			String normalizedContent,
			String normalizedLink,
			String matchedEntry
	) {
		if (!plugin.isDebugSectionEnabled("whitelist")) {
			return;
		}

		String playerName = player == null ? "UNKNOWN" : player.getName();
		String safeOriginal = originalContent == null ? "" : originalContent;
		String safeNormalized = normalizedContent == null ? "" : normalizedContent;
		String safeNormalizedLink = normalizedLink == null ? "" : normalizedLink;
		String safeMatchedEntry = matchedEntry == null ? "" : matchedEntry;

		StringBuilder builder = new StringBuilder();
		builder.append("Whitelist matched: player=").append(playerName)
				.append(", type=").append(type)
				.append(", original=\"").append(safeOriginal).append("\"");

		if (!safeNormalized.isEmpty()) {
			builder.append(", normalized=\"").append(safeNormalized).append("\"");
		}

		if (!safeNormalizedLink.isEmpty()) {
			builder.append(", normalized-link=\"").append(safeNormalizedLink).append("\"");
		}

		builder.append(", matched-entry=\"").append(safeMatchedEntry).append("\"");

		plugin.getLogger().info(builder.toString());
	}

	private void debugCommandWhitelistMatch(
			Player player,
			String originalCommand,
			String normalizedCommand,
			String matchedEntry
	) {
		if (!plugin.isDebugSectionEnabled("command-whitelist")) {
			return;
		}

		String playerName = player == null ? "UNKNOWN" : player.getName();
		String safeOriginalCommand = originalCommand == null ? "" : originalCommand;
		String safeNormalizedCommand = normalizedCommand == null ? "" : normalizedCommand;
		String safeMatchedEntry = matchedEntry == null ? "" : matchedEntry;

		plugin.getLogger().info(
				"Command whitelist matched: player=" + playerName
						+ ", command=\"" + safeOriginalCommand + "\""
						+ ", normalized-command=\"" + safeNormalizedCommand + "\""
						+ ", matched-entry=\"" + safeMatchedEntry + "\""
		);
	}
}