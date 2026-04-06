package basementhost.randomchad.moderation;

import basementhost.randomchad.AiModerationService;
import org.bukkit.entity.Player;

public class NoopAiModerationService implements AiModerationService {

	@Override
	public ModerationResult moderate(Player player, String message) {
		return new ModerationResult(
				false,
				false,
				ModerationCategory.SAFE,
				0,
				"AI moderation is not enabled",
				message,
				message,
				message
		);
	}
}