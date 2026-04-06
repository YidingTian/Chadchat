package basementhost.randomchad.moderation;

public class AutoMuteStage {
	private final int threshold;
	private final long durationSeconds;
	private final String reason;

	public AutoMuteStage(int threshold, long durationSeconds, String reason) {
		this.threshold = threshold;
		this.durationSeconds = durationSeconds;
		this.reason = reason;
	}

	public int getThreshold() {
		return threshold;
	}

	public long getDurationSeconds() {
		return durationSeconds;
	}

	public String getReason() {
		return reason;
	}
}