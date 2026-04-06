package basementhost.randomchad.moderation;

public class ModerationResult {
	private final boolean flagged;
	private final boolean shouldReplace;
	private final ModerationCategory category;
	private final int score;
	private final String reason;
	private final String originalMessage;
	private final String normalizedMessage;
	private final String finalMessage;

	public ModerationResult(boolean flagged,
							boolean shouldReplace,
							ModerationCategory category,
							int score,
							String reason,
							String originalMessage,
							String normalizedMessage,
							String finalMessage) {
		this.flagged = flagged;
		this.shouldReplace = shouldReplace;
		this.category = category;
		this.score = score;
		this.reason = reason;
		this.originalMessage = originalMessage;
		this.normalizedMessage = normalizedMessage;
		this.finalMessage = finalMessage;
	}

	public boolean isFlagged() {
		return flagged;
	}

	public boolean shouldReplace() {
		return shouldReplace;
	}

	public ModerationCategory getCategory() {
		return category;
	}

	public int getScore() {
		return score;
	}

	public String getReason() {
		return reason;
	}

	public String getOriginalMessage() {
		return originalMessage;
	}

	public String getNormalizedMessage() {
		return normalizedMessage;
	}

	public String getFinalMessage() {
		return finalMessage;
	}
}