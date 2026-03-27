package basementhost.randomchad.translation;

import java.util.UUID;

public class TranslationProfile {

	private final UUID uuid;
	private String targetLanguage;
	private int remainingQuota;
	private boolean receivedInitialQuota;
	private long lastRefillTimestamp;

	public TranslationProfile(UUID uuid, String targetLanguage, int remainingQuota, boolean receivedInitialQuota, long lastRefillTimestamp) {
		this.uuid = uuid;
		this.targetLanguage = targetLanguage;
		this.remainingQuota = remainingQuota;
		this.receivedInitialQuota = receivedInitialQuota;
		this.lastRefillTimestamp = lastRefillTimestamp;
	}

	public UUID getUuid() {
		return uuid;
	}

	public String getTargetLanguage() {
		return targetLanguage;
	}

	public void setTargetLanguage(String targetLanguage) {
		this.targetLanguage = targetLanguage;
	}

	public int getRemainingQuota() {
		return remainingQuota;
	}

	public void setRemainingQuota(int remainingQuota) {
		this.remainingQuota = Math.max(0, remainingQuota);
	}

	public boolean hasReceivedInitialQuota() {
		return receivedInitialQuota;
	}

	public void setReceivedInitialQuota(boolean receivedInitialQuota) {
		this.receivedInitialQuota = receivedInitialQuota;
	}

	public long getLastRefillTimestamp() {
		return lastRefillTimestamp;
	}

	public void setLastRefillTimestamp(long lastRefillTimestamp) {
		this.lastRefillTimestamp = Math.max(0L, lastRefillTimestamp);
	}
}