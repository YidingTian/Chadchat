package basementhost.randomchad;

import basementhost.randomchad.moderation.ModerationResult;
import org.bukkit.entity.Player;

public interface AiModerationService {
	ModerationResult moderate(Player player, String message);
}