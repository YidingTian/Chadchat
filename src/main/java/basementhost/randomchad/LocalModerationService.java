package basementhost.randomchad;

import org.bukkit.entity.Player;

import java.util.Set;
import java.util.regex.Pattern;

public class LocalModerationService implements ModerationService {

	private final ChadchatPlugin plugin;
	private final TextNormalizer textNormalizer = new TextNormalizer();

	private static final Pattern URL_PATTERN = Pattern.compile(
			"(https?://|www\\.|[a-zA-Z0-9-]+\\.(com|net|org|gg|cn|xyz|top|club|vip))",
			Pattern.CASE_INSENSITIVE
	);

	private static final Pattern IP_PATTERN = Pattern.compile(
			"\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{2,5})?\\b"
	);

	public LocalModerationService(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public ModerationResult moderate(Player player, String message) {
		String normalized = textNormalizer.normalize(message);

		Set<String> profanityWords = plugin.getWordListManager().getProfanityWords();
		Set<String> solicitationWords = plugin.getWordListManager().getSolicitationWords();

		if (containsWord(normalized, profanityWords)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.PROFANITY,
					90,
					"Detected profanity",
					message,
					normalized,
					"***"
			);
		}

		if (containsWord(normalized, solicitationWords)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.SOLICITATION,
					80,
					"Detected solicitation keyword",
					message,
					normalized,
					"***"
			);
		}

		if (containsUrl(message) || containsUrl(normalized)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.ADVERTISEMENT,
					85,
					"Detected advertisement or link",
					message,
					normalized,
					"***"
			);
		}

		if (containsIp(message) || containsIp(normalized)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.SERVER_PROMOTION,
					85,
					"Detected server IP promotion",
					message,
					normalized,
					"***"
			);
		}

		return new ModerationResult(
				false,
				false,
				ModerationCategory.SAFE,
				0,
				"Message is safe",
				message,
				normalized,
				message
		);
	}

	private boolean containsWord(String text, Set<String> words) {
		for (String word : words) {
			if (text.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private boolean containsUrl(String text) {
		return URL_PATTERN.matcher(text).find();
	}

	private boolean containsIp(String text) {
		return IP_PATTERN.matcher(text).find();
	}
}