package basementhost.randomchad;

import org.bukkit.entity.Player;

public class LocalModerationService implements ModerationService {

	private final TextNormalizer textNormalizer = new TextNormalizer();

	@Override
	public ModerationResult moderate(Player player, String message) {
		String normalized = textNormalizer.normalize(message);

		return new ModerationResult(
				false,
				false,
				ModerationCategory.SAFE,
				0,
				"Message is safe",
				message,
				normalized,
				message
		);
	}
}