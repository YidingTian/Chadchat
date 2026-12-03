package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.ModerationCategory;
import basementhost.randomchad.model.ModerationResult;
import basementhost.randomchad.model.WordEntry;
import basementhost.randomchad.util.TextNormalizer;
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

		Set<WordEntry> profanityEntries = plugin.getWordListManager().getEntries(ModerationCategory.PROFANITY);
		Set<WordEntry> advertisementEntries = plugin.getWordListManager().getEntries(ModerationCategory.ADVERTISEMENT);
		Set<WordEntry> politicsEntries = plugin.getWordListManager().getEntries(ModerationCategory.POLITICS);

		if (containsWord(normalizedWithSpaces, normalized, profanityEntries, logMatches)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.PROFANITY,
					90,
					plugin.getLanguageManager().getMessage("moderation.reasons.profanity"),
					message,
					normalizedWithSpaces,
					"***"
			);
		}

		if (containsWord(normalizedWithSpaces, normalized, advertisementEntries, logMatches) || containsUrl(message) || containsIp(message)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.ADVERTISEMENT,
					85,
					plugin.getLanguageManager().getMessage("moderation.reasons.advertisement"),
					message,
					normalizedWithSpaces,
					"***"
			);
		}

		if (containsWord(normalizedWithSpaces, normalized, politicsEntries, logMatches)) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.POLITICS,
					85,
					plugin.getLanguageManager().getMessage("moderation.reasons.politics"),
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
				plugin.getLanguageManager().getMessage("moderation.reasons.safe"),
				message,
				normalizedWithSpaces,
				message
		);
	}

	private boolean containsWord(String spacedText, String compactText, Set<WordEntry> entries, boolean logMatches) {
		if ((spacedText == null || spacedText.isEmpty()) && (compactText == null || compactText.isEmpty())) {
			return false;
		}

		if (entries == null || entries.isEmpty()) {
			return false;
		}

		String[] tokens = spacedText == null || spacedText.isEmpty()
				? new String[0]
				: spacedText.split("\\s+");

		for (WordEntry entry : entries) {
			if (entry == null) {
				continue;
			}

			String originalWord = entry.getWord();
			String normalizedWord = entry.getNormalizedWithSpaces();
			String compactWord = entry.getNormalizedCompact();

			if (!normalizedWord.isEmpty()) {
				for (String token : tokens) {
					if (normalizedWord.equals(token)) {
						logLocalMatch("exact-token", token, entry, logMatches);
						return true;
					}

					if (normalizedWord.length() >= 4 && isFuzzyMatch(token, normalizedWord)) {
						logLocalMatch("fuzzy-token", token, entry, logMatches);
						return true;
					}

					if (isSuspiciousAffixMatch(token, normalizedWord)) {
						logLocalMatch("affix", token, entry, logMatches);
						return true;
					}
				}
			}

			if (!compactWord.isEmpty() && compactWord.length() >= 5 && compactText != null && compactText.contains(compactWord)) {
				logLocalMatch("compact-contains", compactWord, entry, logMatches);
				return true;
			}

			if (plugin.isDebugSectionEnabled("local-match") && logMatches && originalWord != null && originalWord.isBlank()) {
				plugin.getLogger().info("Skipped blank word entry from source=" + entry.getSourceFile());
			}
		}

		return false;
	}

	private void logLocalMatch(String matchType, String tokenOrMatch, WordEntry entry, boolean logMatches) {
		if (!logMatches || !plugin.isDebugSectionEnabled("local-match")) {
			return;
		}

		String safeType = matchType == null ? "" : matchType;
		String safeToken = tokenOrMatch == null ? "" : tokenOrMatch;
		String safeWord = entry.getWord() == null ? "" : entry.getWord();
		String safeLanguage = entry.getLanguage() == null ? "generic" : entry.getLanguage();
		String safeSource = entry.getSourceFile() == null ? "unknown" : entry.getSourceFile();

		plugin.getLogger().info(
				"Local moderation match: type=" + safeType
						+ ", token=\"" + safeToken + "\""
						+ ", word=\"" + safeWord + "\""
						+ ", language=\"" + safeLanguage + "\""
						+ ", source=\"" + safeSource + "\""
		);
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

		int tokenLength = squashedToken.length();
		int wordLength = squashedWord.length();
		int lengthDifference = Math.abs(tokenLength - wordLength);

		if (lengthDifference > 1) {
			return false;
		}

		int minLength = Math.min(tokenLength, wordLength);

		if (minLength < 5) {
			return false;
		}

		int distance = levenshteinDistance(squashedToken, squashedWord);

		if (minLength <= 7) {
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