package basementhost.randomchad.service;

import basementhost.randomchad.model.ModerationResult;

public interface AiModerationService {
	// Pass a name snapshot so network workers never need to read a live player.
	ModerationResult moderate(String playerName, String message);
}
