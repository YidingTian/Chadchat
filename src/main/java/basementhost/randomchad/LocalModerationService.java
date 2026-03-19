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
		return moderate(player, message, true);
	}

	public ModerationResult moderateSilently(Player player, String message) {
		return moderate(player, message, false);
	}

	private ModerationResult moderate(Player player, String message, boolean logMatches) {
		String normalized = textNormalizer.normalize(message);
		String normalizedWithSpaces = textNormalizer.normalizeKeepingSpaces(message);

		Set<String> profanityWords = plugin.getWordListManager().getWords(ModerationCategory.PROFANITY);
		Set<String> advertisementWords = plugin.getWordListManager().getWords(ModerationCategory.ADVERTISEMENT);
		Set<String> politicsWords = plugin.getWordListManager().getWords(ModerationCategory.POLITICS);

		if (containsWord(normalizedWithSpaces, normalized, profanityWords, logMatches)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.PROFANITY,
					90,
					"Detected profanity",
					message,
					normalizedWithSpaces,
					"***"
			);
		}

		if (containsWord(normalizedWithSpaces, normalized, advertisementWords, logMatches) || containsUrl(message) || containsIp(message)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.ADVERTISEMENT,
					85,
					"Detected advertisement-related content",
					message,
					normalizedWithSpaces,
					"***"
			);
		}

		if (containsWord(normalizedWithSpaces, normalized, politicsWords, logMatches)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.POLITICS,
					85,
					"Detected political content",
					message,
					normalizedWithSpaces,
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
				normalizedWithSpaces,
				message
		);
	}

	private boolean containsWord(String spacedText, String compactText, Set<String> words, boolean logMatches) {
		if ((spacedText == null || spacedText.isEmpty()) && (compactText == null || compactText.isEmpty())) {
			return false;
		}

		if (words == null || words.isEmpty()) {
			return false;
		}

		String[] tokens = spacedText == null || spacedText.isEmpty()
				? new String[0]
				: spacedText.split("\\s+");

		for (String word : words) {
			if (word == null || word.isBlank()) {
				continue;
			}

			String normalizedWord = textNormalizer.normalizeKeepingSpaces(word);
			String compactWord = textNormalizer.normalize(word);

			if (!normalizedWord.isEmpty()) {
				for (String token : tokens) {
					if (normalizedWord.equals(token)) {
						if (logMatches && plugin.isDebugSectionEnabled("local-match")) {
							plugin.getLogger().info("Local moderation exact token match=\"" + normalizedWord + "\"");
						}
						return true;
					}

					if (normalizedWord.length() >= 4 && isFuzzyMatch(token, normalizedWord)) {
						if (logMatches && plugin.isDebugSectionEnabled("local-match")) {
							plugin.getLogger().info("Local moderation fuzzy token match: token=\"" + token + "\", word=\"" + normalizedWord + "\"");
						}
						return true;
					}

					if (isSuspiciousAffixMatch(token, normalizedWord)) {
						if (logMatches && plugin.isDebugSectionEnabled("local-match")) {
							plugin.getLogger().info("Local moderation affix match: token=\"" + token + "\", word=\"" + normalizedWord + "\"");
						}
						return true;
					}
				}
			}

			if (!compactWord.isEmpty() && compactWord.length() >= 5 && compactText != null && compactText.contains(compactWord)) {
				if (logMatches && plugin.isDebugSectionEnabled("local-match")) {
					plugin.getLogger().info("Local moderation compact contains match=\"" + compactWord + "\"");
				}
				return true;
			}
		}

		return false;
	}

	private String squashRepeatedLetters(String input) {
		if (input == null || input.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		char lastChar = 0;
		for (char c : input.toCharArray()) {
			if (c != lastChar) {
				sb.append(c);
				lastChar = c;
			}
		}
		return sb.toString();
	}

	private int levenshteinDistance(String a, String b) {
		if (a == null) a = "";
		if (b == null) b = "";
		int[][] dp = new int[a.length() + 1][b.length() + 1];
		for (int i = 0; i <= a.length(); i++) {
			dp[i][0] = i;
		}
		for (int j = 0; j <= b.length(); j++) {
			dp[0][j] = j;
		}
		for (int i = 1; i <= a.length(); i++) {
			for (int j = 1; j <= b.length(); j++) {
				int cost = (a.charAt(i - 1) == b.charAt(j - 1)) ? 0 : 1;
				dp[i][j] = Math.min(
						Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
						dp[i - 1][j - 1] + cost
				);
			}
		}
		return dp[a.length()][b.length()];
	}

	private boolean isFuzzyMatch(String token, String normalizedWord) {
		if (token == null || token.isEmpty() || normalizedWord == null || normalizedWord.isEmpty()) {
			return false;
		}
		if (token.equals(normalizedWord)) {
			return true;
		}
		String squashedToken = squashRepeatedLetters(token);
		String squashedWord = squashRepeatedLetters(normalizedWord);
		if (squashedToken.equals(squashedWord)) {
			return true;
		}
		int distance = levenshteinDistance(squashedToken, squashedWord);
		if (normalizedWord.length() <= 4) {
			return distance <= 1;
		}
		return distance <= 2;
	}

	private boolean isSuspiciousAffixMatch(String token, String word) {
		if (token == null || token.isEmpty() || word == null || word.isEmpty()) {
			return false;
		}
		if (token.equals(word)) {
			return false;
		}
		if (word.length() <= 3) {
			return token.startsWith(word) || token.endsWith(word);
		}
		if (word.length() <= 5) {
			return token.startsWith(word) || token.endsWith(word) || token.contains(word);
		}
		return token.contains(word);
	}

	private boolean containsUrl(String text) {
		return URL_PATTERN.matcher(text).find();
	}

	private boolean containsIp(String text) {
		return IP_PATTERN.matcher(text).find();
	}
}