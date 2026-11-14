package basementhost.randomchad.service;

import basementhost.randomchad.model.ModerationResult;
import org.bukkit.entity.Player;

public interface ModerationService {
	ModerationResult moderate(Player player, String message);
}