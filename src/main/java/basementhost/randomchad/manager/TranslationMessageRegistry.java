package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.TranslatableMessage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public class TranslationMessageRegistry {

	private final ChadchatPlugin plugin;
	private final Map<String, TranslatableMessage> messages = new LinkedHashMap<>();
	private final AtomicLong counter = new AtomicLong(0);
	private final long expireMillis;

	public TranslationMessageRegistry(ChadchatPlugin plugin) {
		this.plugin = plugin;
		long expireMinutes = plugin.getConfig().getLong("translation.message-registry.expire-minutes", 30);
		this.expireMillis = expireMinutes * 60L * 1000L;
	}

	public String registerMessage(UUID senderUuid, String senderName, String originalMessage) {
		cleanupExpiredMessages();

		String messageId = "msg-" + counter.incrementAndGet();
		TranslatableMessage message = new TranslatableMessage(
				messageId,
				senderUuid,
				senderName,
				originalMessage,
				System.currentTimeMillis()
		);

		messages.put(messageId, message);

		if (plugin.isDebugSectionEnabled("translation-registry")) {
			plugin.getLogger().info("Registered translatable message: " + messageId
					+ " sender=" + senderName
					+ " content=\"" + originalMessage + "\"");
		}

		return messageId;
	}

	public TranslatableMessage getMessage(String messageId) {
		if (messageId == null || messageId.isBlank()) {
			return null;
		}

		cleanupExpiredMessages();

		TranslatableMessage message = messages.get(messageId);
		if (message == null) {
			return null;
		}

		if (isExpired(message)) {
			messages.remove(messageId);
			return null;
		}

		return message;
	}

	public void cleanupExpiredMessages() {
		Iterator<Map.Entry<String, TranslatableMessage>> iterator = messages.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<String, TranslatableMessage> entry = iterator.next();
			if (isExpired(entry.getValue())) {
				iterator.remove();
			}
		}
	}

	private boolean isExpired(TranslatableMessage message) {
		long age = System.currentTimeMillis() - message.getCreatedAt();
		return age > expireMillis;
	}
}