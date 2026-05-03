package basementhost.randomchad.translation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class UntranslatableMessageRegistry {

	private final Map<String, String> blockedMessages = new ConcurrentHashMap<>();

	public void markUntranslatable(String messageId, String reason) {
		if (messageId == null || messageId.isBlank()) {
			return;
		}

		String finalReason = (reason == null || reason.isBlank())
				? "untranslatable"
				: reason;

		blockedMessages.put(messageId, finalReason);
	}

	public boolean isUntranslatable(String messageId) {
		if (messageId == null || messageId.isBlank()) {
			return false;
		}
		return blockedMessages.containsKey(messageId);
	}

	public String getReason(String messageId) {
		if (messageId == null || messageId.isBlank()) {
			return null;
		}
		return blockedMessages.get(messageId);
	}

	public void clear() {
		blockedMessages.clear();
	}
}