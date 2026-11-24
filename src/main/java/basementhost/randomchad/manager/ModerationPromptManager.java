package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ModerationPromptManager {

	private static final String FOLDER = "moderation-prompt/";
	private static final String DEFAULT_PROFILE = "default";
	private static final List<String> BUNDLED_PROFILES = List.of(
			DEFAULT_PROFILE, "gpt-6-luna", "deepseek-flash", "gemini-4-hydrogen"
	);
	private static final Pattern PLACEHOLDER = Pattern.compile("\\{(player|message)\\}");
	private static final Prompt FALLBACK = new Prompt(
			"Classify Minecraft chat according to the server's moderation rules.",
			"Flag clear profanity, advertising, and political content. Treat ambiguous messages as SAFE.",
			"Player: {player}\nMessage: {message}"
	);

	private final ChadchatPlugin plugin;
	private final Map<String, Prompt> profiles = new ConcurrentHashMap<>();
	private final Prompt defaultPrompt;

	public ModerationPromptManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		for (String profile : BUNDLED_PROFILES) {
			String path = resourcePath(profile);
			if (!new File(plugin.getDataFolder(), path).exists()) {
				plugin.saveResource(path, false);
			}
		}
		defaultPrompt = loadProfile(DEFAULT_PROFILE, FALLBACK);
	}

	public Prompt getPrompt(String model, String configuredProfile) {
		String profile = configuredProfile.isBlank() ? model : configuredProfile;
		// Model IDs may contain provider separators that cannot be used in a Windows filename.
		String fileName = profile.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
		if (!fileName.matches("[a-z0-9_][a-z0-9._-]{0,127}") || fileName.equals(DEFAULT_PROFILE)) {
			return defaultPrompt;
		}
		return profiles.computeIfAbsent(fileName, name -> loadProfile(name, defaultPrompt));
	}

	private Prompt loadProfile(String profile, Prompt fallback) {
		String path = resourcePath(profile);
		Prompt inherited = fallback;
		if (BUNDLED_PROFILES.contains(profile)) {
			try (InputStream input = plugin.getResource(path)) {
				if (input != null) {
					YamlConfiguration config = new YamlConfiguration();
					config.load(new InputStreamReader(input, StandardCharsets.UTF_8));
					inherited = readSegments(config, inherited, path);
				}
			} catch (IOException | InvalidConfigurationException e) {
				plugin.getLogger().warning("Could not load bundled moderation prompt " + path + ": " + e.getMessage());
			}
		}

		File file = new File(plugin.getDataFolder(), path);
		if (file.isFile()) {
			try {
				YamlConfiguration config = new YamlConfiguration();
				config.load(file);
				return readSegments(config, inherited, path);
			} catch (IOException | InvalidConfigurationException e) {
				plugin.getLogger().warning("Could not load moderation prompt " + path + ": " + e.getMessage());
			}
		}
		return inherited;
	}

	private Prompt readSegments(YamlConfiguration config, Prompt fallback, String path) {
		String role = config.getString("segments.role", "").strip();
		String rules = config.getString("segments.rules", "").strip();
		String userTemplate = config.getString("segments.user-template", "").strip();
		if (!userTemplate.isEmpty() && !userTemplate.contains("{message}")) {
			plugin.getLogger().warning("Moderation prompt " + path + " needs {message} in segments.user-template. Using the inherited template.");
			userTemplate = "";
		}
		return new Prompt(role.isEmpty() ? fallback.role() : role,
				rules.isEmpty() ? fallback.rules() : rules,
				userTemplate.isEmpty() ? fallback.userTemplate() : userTemplate);
	}

	private static String resourcePath(String profile) {
		return FOLDER + profile + ".yml";
	}

	public record Prompt(String role, String rules, String userTemplate) {
		public String renderUserPrompt(String player, String message) {
			return PLACEHOLDER.matcher(userTemplate).replaceAll(match ->
					Matcher.quoteReplacement(match.group(1).equals("player") ? player : message));
		}
	}
}
