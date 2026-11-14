package basementhost.randomchad.manager;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StreamModeManager {

	private final Set<UUID> enabledPlayers = ConcurrentHashMap.newKeySet();

	public boolean isEnabled(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		return enabledPlayers.contains(uuid);
	}

	public boolean enable(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		return enabledPlayers.add(uuid);
	}

	public boolean disable(UUID uuid) {
		if (uuid == null) {
			return false;
		}
		return enabledPlayers.remove(uuid);
	}

	public boolean toggle(UUID uuid) {
		if (uuid == null) {
			return false;
		}

		if (enabledPlayers.contains(uuid)) {
			enabledPlayers.remove(uuid);
			return false;
		}

		enabledPlayers.add(uuid);
		return true;
	}

	public void clear() {
		enabledPlayers.clear();
	}
}