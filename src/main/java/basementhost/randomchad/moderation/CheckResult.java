package basementhost.randomchad.moderation;
// checking if message is command
public class CheckResult {
	private final boolean allowed;
	private final String reason;
	public CheckResult(boolean allowed, String reason) {
		this.allowed = allowed;
		this.reason = reason;
	}
	public boolean isAllowed() {
		return allowed;
	}
	public String getReason() {
		return reason;
	}
	public static CheckResult allowed() {
		return new CheckResult(true, "");
	}
	public static CheckResult denied(String reason) {
		return new CheckResult(false, reason);
	}
}
