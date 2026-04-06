package basementhost.randomchad.moderation;

import org.bukkit.entity.Player;

public interface ModerationService {
	ModerationResult moderate(Player player, String message);
}