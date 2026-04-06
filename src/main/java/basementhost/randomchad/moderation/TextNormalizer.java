package basementhost.randomchad.moderation;

public class TextNormalizer {

	public String normalize(String input) {
		if (input == null || input.isEmpty()) {
			return "";
		}

		String text = toHalfWidth(input);
		text = text.toLowerCase();
		// text = replaceLeetCharacters(text);
		text = removeSeparatorsBetweenLetters(text);
		text = collapseSpaces(text).trim();

		return text;
	}

	public String normalizeKeepingSpaces(String input) {
		if (input == null || input.isEmpty()) {
			return "";
		}

		String text = toHalfWidth(input);
		text = text.toLowerCase();
		// text = replaceLeetCharacters(text);
		text = collapseSpaces(text).trim();

		return text;
	}

	private String toHalfWidth(String input) {
		StringBuilder sb = new StringBuilder();

		for (char c : input.toCharArray()) {
			if (c == 12288) {
				sb.append(' ');
			} else if (c >= 65281 && c <= 65374) {
				sb.append((char) (c - 65248));
			} else {
				sb.append(c);
			}
		}

		return sb.toString();
	}

	private String replaceLeetCharacters(String input) {
		return input
				.replace('0', 'o')
				.replace('1', 'i')
				.replace('3', 'e')
				.replace('4', 'a')
				.replace('5', 's')
				.replace('7', 't');
	}

	private String removeSeparatorsBetweenLetters(String input) {
		return input.replaceAll("(?i)([a-z])[^a-z0-9\\u4e00-\\u9fa5]+(?=[a-z])", "$1");
	}

	private String collapseSpaces(String input) {
		return input.replaceAll("\\s+", " ");
	}
}