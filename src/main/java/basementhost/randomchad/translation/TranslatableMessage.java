package basementhost.randomchad.translation;

import java.util.UUID;

public class TranslatableMessage {

	private final String messageId;
	private final UUID senderUuid;
	private final String senderName;
	private final String originalMessage;
	private final long createdAt;

	public TranslatableMessage(String messageId, UUID senderUuid, String senderName, String originalMessage, long createdAt) {
		this.messageId = messageId;
		this.senderUuid = senderUuid;
		this.senderName = senderName;
		this.originalMessage = originalMessage;
		this.createdAt = createdAt;
	}

	public String getMessageId() {
		return messageId;
	}

	public UUID getSenderUuid() {
		return senderUuid;
	}

	public String getSenderName() {
		return senderName;
	}

	public String getOriginalMessage() {
		return originalMessage;
	}

	public long getCreatedAt() {
		return createdAt;
	}
}