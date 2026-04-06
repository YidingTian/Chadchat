package basementhost.randomchad;

import basementhost.randomchad.moderation.ModerationCategory;

import java.util.Objects;

public class WordEntry {
	private final String word;
	private final String normalizedWithSpaces;
	private final String normalizedCompact;
	private final ModerationCategory category;
	private final String language;
	private final String sourceFile;

	public WordEntry(
			String word,
			String normalizedWithSpaces,
			String normalizedCompact,
			ModerationCategory category,
			String language,
			String sourceFile
	) {
		this.word = word;
		this.normalizedWithSpaces = normalizedWithSpaces;
		this.normalizedCompact = normalizedCompact;
		this.category = category;
		this.language = language;
		this.sourceFile = sourceFile;
	}

	public String getWord() {
		return word;
	}

	public String getNormalizedWithSpaces() {
		return normalizedWithSpaces;
	}

	public String getNormalizedCompact() {
		return normalizedCompact;
	}

	public ModerationCategory getCategory() {
		return category;
	}

	public String getLanguage() {
		return language;
	}

	public String getSourceFile() {
		return sourceFile;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof WordEntry that)) return false;
		return Objects.equals(normalizedWithSpaces, that.normalizedWithSpaces)
				&& Objects.equals(normalizedCompact, that.normalizedCompact)
				&& category == that.category
				&& Objects.equals(language, that.language);
	}

	@Override
	public int hashCode() {
		return Objects.hash(normalizedWithSpaces, normalizedCompact, category, language);
	}
}