package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.CheckResult;
import basementhost.randomchad.model.MessageRecord;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ChatRateLimiter {
	private final ChadchatPlugin plugin;
	private final Map<UUID, List<MessageRecord>> playerRecords = new ConcurrentHashMap<>();

	public ChatRateLimiter(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}

	public CheckResult checkAndRecord(UUID playerId, int contentLength) {
		FileConfiguration config = plugin.getConfig();

		boolean messageLimitEnabled = config.getBoolean("chat-limits.messages.enabled");
		int maxMessages = config.getInt("chat-limits.messages.max-count");
		int messageWindowSeconds = config.getInt("chat-limits.messages.per-seconds");

		boolean characterLimitEnabled = config.getBoolean("chat-limits.characters.enabled");
		int maxCharacters = config.getInt("chat-limits.characters.max-count");
		int characterWindowSeconds = config.getInt("chat-limits.characters.per-seconds");

		long now = System.currentTimeMillis();

		List<MessageRecord> records = playerRecords.computeIfAbsent(playerId, k -> new ArrayList<>());

		synchronized (records) {
			long maxWindowMillis = Math.max(messageWindowSeconds, characterWindowSeconds) * 1000L;
			long oldestAllowedTime = now - maxWindowMillis;

			Iterator<MessageRecord> iterator = records.iterator();
			while (iterator.hasNext()) {
				MessageRecord record = iterator.next();
				if (record.getTimestamp() < oldestAllowedTime) {
					iterator.remove();
				}
			}

			if (messageLimitEnabled) {
				int recentMessageCount = 0;
				long messageWindowStart = now - (messageWindowSeconds * 1000L);

				for (MessageRecord record : records) {
					if (record.getTimestamp() >= messageWindowStart) {
						recentMessageCount++;
					}
				}

				if (recentMessageCount >= maxMessages) {
					String message = plugin.getLanguageManager().getMessage(
							"messages.too-many-messages",
							"{seconds}",
							String.valueOf(messageWindowSeconds)
					);
					return CheckResult.denied(message);
				}
			}

			if (characterLimitEnabled) {
				int recentCharacterCount = 0;
				long characterWindowStart = now - (characterWindowSeconds * 1000L);

				for (MessageRecord record : records) {
					if (record.getTimestamp() >= characterWindowStart) {
						recentCharacterCount += record.getLength();
					}
				}

				if (recentCharacterCount + contentLength > maxCharacters) {
					String message = plugin.getLanguageManager().getMessage(
							"messages.too-many-characters",
							"{seconds}",
							String.valueOf(characterWindowSeconds)
					);
					return CheckResult.denied(message);
				}
			}

			records.add(new MessageRecord(now, contentLength));
		}

		return CheckResult.allowed();
	}
}