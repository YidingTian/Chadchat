package basementhost.randomchad.moderation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ModerationStrikeManager {

	private final Map<UUID, Integer> strikes = new HashMap<>();

	public int addStrike(UUID uuid) {
		int newCount = getStrikes(uuid) + 1;
		strikes.put(uuid, newCount);
		return newCount;
	}

	public int getStrikes(UUID uuid) {
		return strikes.getOrDefault(uuid, 0);
	}

	public void resetStrikes(UUID uuid) {
		strikes.remove(uuid);
	}

	public void setStrikes(UUID uuid, int value) {
		if (value <= 0) {
			strikes.remove(uuid);
		} else {
			strikes.put(uuid, value);
		}
	}

	public int reduceStrikes(UUID uuid, int amount) {
		if (amount <= 0) {
			return getStrikes(uuid);
		}

		int current = getStrikes(uuid);
		int updated = Math.max(0, current - amount);

		if (updated == 0) {
			strikes.remove(uuid);
		} else {
			strikes.put(uuid, updated);
		}

		return updated;
	}
}