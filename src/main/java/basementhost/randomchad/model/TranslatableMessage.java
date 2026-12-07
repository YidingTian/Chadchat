package basementhost.randomchad.model;

import java.util.Set;
import java.util.UUID;

public class TranslatableMessage {

	private final String messageId;
	private final UUID senderUuid;
	private final String senderName;
	private final String originalMessage;
	private final long createdAt;
	private final Set<UUID> permittedViewers;

	public TranslatableMessage(String messageId, UUID senderUuid, String senderName, String originalMessage,
							   long createdAt, Set<UUID> permittedViewers) {
		this.messageId = messageId;
		this.senderUuid = senderUuid;
		this.senderName = senderName;
		this.originalMessage = originalMessage;
		this.createdAt = createdAt;
		this.permittedViewers = permittedViewers == null ? null : Set.copyOf(permittedViewers);
	}

	public boolean canView(UUID viewer) {
		return permittedViewers == null || permittedViewers.contains(viewer);
	}

	public boolean isCrossServer() {
		return permittedViewers != null;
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