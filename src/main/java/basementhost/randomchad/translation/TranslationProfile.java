package basementhost.randomchad.translation;

import java.util.UUID;

public class TranslationProfile {

	private final UUID uuid;
	private String targetLanguage;
	private int remainingQuota;
	private String lastResetDate;

	public TranslationProfile(UUID uuid, String targetLanguage, int remainingQuota, String lastResetDate) {
		this.uuid = uuid;
		this.targetLanguage = targetLanguage;
		this.remainingQuota = remainingQuota;
		this.lastResetDate = lastResetDate;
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
		this.remainingQuota = remainingQuota;
	}

	public String getLastResetDate() {
		return lastResetDate;
	}

	public void setLastResetDate(String lastResetDate) {
		this.lastResetDate = lastResetDate;
	}
}