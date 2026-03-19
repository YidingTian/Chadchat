package basementhost.randomchad;

import org.bukkit.entity.Player;

public interface AiModerationService {
	ModerationResult moderate(Player player, String message);
}