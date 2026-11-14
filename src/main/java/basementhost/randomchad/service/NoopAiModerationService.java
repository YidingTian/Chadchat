package basementhost.randomchad.service;

import basementhost.randomchad.model.ModerationCategory;
import basementhost.randomchad.model.ModerationResult;

public class NoopAiModerationService implements AiModerationService {

	@Override
	public ModerationResult moderate(String playerName, String message) {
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
