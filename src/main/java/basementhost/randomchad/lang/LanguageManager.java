package basementhost.randomchad.lang;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.util.ChatTextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LanguageManager {
	private static final String DEFAULT_LANGUAGE = "en_us";
	private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z0-9_-]+)\\}");
	private final ChadchatPlugin plugin;
	private volatile LanguageFiles languageFiles;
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
		String language = plugin.getConfig().getString("language", DEFAULT_LANGUAGE).trim();
		File langFile = new File(langFolder, language + ".yml");
		String languageId = language.toLowerCase(Locale.ROOT).replace('-', '_');
		if (!language.matches("[A-Za-z0-9_.-]+") || !langFile.isFile()) {
			if (languageId.matches("[a-z0-9_.-]+") && new File(langFolder, languageId + ".yml").isFile()) {
				langFile = new File(langFolder, languageId + ".yml");
			} else {
				plugin.getLogger().warning("Language file " + language + ".yml was not found. Using en_us.yml.");
				languageId = DEFAULT_LANGUAGE;
				langFile = new File(langFolder, DEFAULT_LANGUAGE + ".yml");
			}
		}
		// Existing language files keep their overrides and get newly added keys from the bundled locale.
		YamlConfiguration english = loadBundledLanguage(DEFAULT_LANGUAGE);
		YamlConfiguration bundled = languageId.equals(DEFAULT_LANGUAGE) ? english : loadBundledLanguage(languageId);
		languageFiles = new LanguageFiles(YamlConfiguration.loadConfiguration(langFile), bundled, english);
	}

	private YamlConfiguration loadBundledLanguage(String language) {
		try (InputStream input = plugin.getResource("lang/" + language + ".yml")) {
			if (input != null) {
				return YamlConfiguration.loadConfiguration(new InputStreamReader(input, StandardCharsets.UTF_8));
			}
		} catch (IOException e) {
			plugin.getLogger().warning("Could not load bundled language " + language + ": " + e.getMessage());
		}
		return new YamlConfiguration();
	}
	private void saveLangFileIfNotExists(String fileName) {
		File langFile = new File(plugin.getDataFolder(), "lang/" + fileName);
		if (!langFile.exists()) {
			plugin.saveResource("lang/" + fileName, false);
		}
	}
	public String getMessage(String path) {
		return getMessageOrDefault(path, "Missing message: " + path);
	}

	public String getMessageOrDefault(String path, String fallback) {
		LanguageFiles files = languageFiles;
		if (files == null) {
			return fallback;
		}
		String custom = files.custom().getString(path);
		if (custom != null) {
			return custom;
		}
		String bundled = files.bundled().getString(path);
		return bundled != null ? bundled : files.english().getString(path, fallback);
	}
	public String getMessage(String path, String placeholder, String value) {
		return getMessage(path).replace(placeholder, value);
	}
	public String getMessage(String path, Map<String, String> placeholders) {
		return PLACEHOLDER.matcher(getMessage(path)).replaceAll(match ->
				Matcher.quoteReplacement(placeholders.getOrDefault(match.group(), match.group())));
	}

	public Component getFormattedMessage(String path, Map<String, String> values) {
		String template = getMessage(path);
		try {
			return format(template, values);
		} catch (ParsingException e) {
			return Component.text(PLACEHOLDER.matcher(template).replaceAll(match ->
					Matcher.quoteReplacement(values.getOrDefault(match.group(1), match.group()))));
		}
	}

	public static Component format(String template, Map<String, String> values) {
		// Only parse the template. Player text and substituted values stay literal.
		TagResolver.Builder tags = TagResolver.builder();
		for (Map.Entry<String, String> entry : values.entrySet()) {
			tags.resolver(Placeholder.unparsed(entry.getKey(), entry.getValue()));
		}
		String tagged = PLACEHOLDER.matcher(template).replaceAll(match -> values.containsKey(match.group(1))
				? "<" + match.group(1) + ">" : match.group());
		return ChatTextUtil.parseFormat(tagged, tags.build());
	}

	public String getOperatorDisplayName(String operator) {
		if (operator == null || operator.isEmpty()) {
			return getMessage("placeholder.empty");
		}
		return switch (operator) {
			case "CONSOLE" -> getMessage("moderation.operators.console");
			case "AutoModeration" -> getMessage("moderation.operators.automatic");
			default -> operator;
		};
	}

	private record LanguageFiles(YamlConfiguration custom, YamlConfiguration bundled, YamlConfiguration english) {
	}
}
