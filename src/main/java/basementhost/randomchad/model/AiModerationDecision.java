package basementhost.randomchad.model;

public class AiModerationDecision {
	private boolean flagged;
	private String category;
	private int score;
	private String reason;

	public boolean isFlagged() {
		return flagged;
	}

	public String getCategory() {
		return category;
	}

	public int getScore() {
		return score;
	}

	public String getReason() {
		return reason;
	}
}