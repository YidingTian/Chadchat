package basementhost.randomchad.model;

import java.util.UUID;

public record CrossServerChatMessage(String origin, UUID senderId, String senderName,
									 String displayName, String body, String plainText, String formatContext) {
	public static final int MAX_TEXT_LENGTH = 4096;
	public static final int MAX_COMPONENT_LENGTH = 65536;
	public static final int MAX_FORMAT_CONTEXT_LENGTH = 32768;

	public CrossServerChatMessage {
		if (origin == null || !origin.matches("[A-Za-z0-9_.-]{1,64}") || senderId == null
				|| senderName == null || senderName.isBlank() || senderName.length() > 64
				|| displayName == null || displayName.length() > MAX_COMPONENT_LENGTH
				|| body == null || body.length() > MAX_COMPONENT_LENGTH
				|| plainText == null || plainText.isBlank() || plainText.length() > MAX_TEXT_LENGTH) {
			throw new IllegalArgumentException("Invalid cross-server chat message");
		}
		if (formatContext != null && formatContext.length() > MAX_FORMAT_CONTEXT_LENGTH) {
			formatContext = null;
		}
	}
}
