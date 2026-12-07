package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.FallbackMode;
import basementhost.randomchad.model.ModerationCategory;
import basementhost.randomchad.model.ModerationMode;
import basementhost.randomchad.model.ModerationResult;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class HybridModerationService implements ModerationService {

	private final ChadchatPlugin plugin;
	private final LocalModerationService localModerationService;
	private final AiModerationService aiModerationService;

	public HybridModerationService(
			ChadchatPlugin plugin,
			LocalModerationService localModerationService,
			AiModerationService aiModerationService
	) {
		this.plugin = plugin;
		this.localModerationService = localModerationService;
		this.aiModerationService = aiModerationService;
	}

	@Override
	public ModerationResult moderate(Player player, String message) {
		ModerationMode mode = getModerationMode();

		if (mode == ModerationMode.LOCAL_ONLY) {
			return localModerationService.moderate(player, message);
		}

		if (mode == ModerationMode.AI_ALL) {
			ModerationResult localResult = localModerationService.moderate(player, message);

			try {
				return aiModerationService.moderate(player.getName(), message);
			} catch (Exception e) {
				return applyFallback(message, localResult, e);
			}
		}

		ModerationResult localResult = localModerationService.moderate(player, message);

		if (!shouldSendToAi(localResult)) {
			return localResult;
		}

		try {
			return aiModerationService.moderate(player.getName(), message);
		} catch (Exception e) {
			return applyFallback(message, localResult, e);
		}
	}

	public ModerationMode getModerationMode() {
		String modeText = plugin.getConfig().getString("ai-moderation.mode", "LOCAL_ONLY");

		try {
			ModerationMode mode = ModerationMode.valueOf(modeText.toUpperCase());

			if (!plugin.getConfig().getBoolean("ai-moderation.enabled", false)) {
				return ModerationMode.LOCAL_ONLY;
			}

			return mode;
		} catch (IllegalArgumentException e) {
			return ModerationMode.LOCAL_ONLY;
		}
	}

	public boolean shouldUseAiPath(Player player, String message) {
		ModerationMode mode = getModerationMode();

		if (mode == ModerationMode.LOCAL_ONLY) {
			return false;
		}

		if (mode == ModerationMode.AI_ALL) {
			return true;
		}

		ModerationResult localResult = localModerationService.moderateSilently(message);
		return shouldSendToAi(localResult);
	}

	public ModerationResult moderateReceivedChat(String message) {
		return localModerationService.moderateSilently(message);
	}

	public ModerationResult moderateLocalOnly(Player player, String message) {
		return localModerationService.moderate(player, message);
	}

	public CompletableFuture<ModerationResult> moderateAsync(Player player, String message) {
		ModerationMode mode = getModerationMode();
		// Read the player and shared word lists before starting the network worker.
		String playerName = player.getName();
		ModerationResult localResult = localModerationService.moderate(player, message);

		if (mode == ModerationMode.LOCAL_ONLY
				|| (mode != ModerationMode.AI_ALL && !shouldSendToAi(localResult))) {
			return CompletableFuture.completedFuture(localResult);
		}

		return CompletableFuture.supplyAsync(() -> {
			try {
				return aiModerationService.moderate(playerName, message);
			} catch (Exception e) {
				return applyFallback(message, localResult, e);
			}
		});
	}

	private boolean shouldSendToAi(ModerationResult localResult) {
		if (localResult == null) {
			return false;
		}

		boolean reviewSafeMessages = plugin.getConfig().getBoolean("ai-moderation.trigger.review-safe-messages", false);
		int minLocalScore = plugin.getConfig().getInt("ai-moderation.trigger.min-local-score", 70);

		if (localResult.isFlagged()) {
			return localResult.getScore() >= minLocalScore;
		}

		return reviewSafeMessages;
	}

	private ModerationResult applyFallback(String message, ModerationResult localResult, Exception e) {
		FallbackMode fallbackMode = getFallbackMode();

		plugin.getLogger().warning(
				"AI moderation failed, applying fallback=" + fallbackMode + ": " + e.getMessage()
		);

		if (fallbackMode == FallbackMode.ALLOW) {
			return new ModerationResult(
					false,
					false,
					ModerationCategory.SAFE,
					0,
					plugin.getLanguageManager().getMessage("moderation.reasons.fallback-allow"),
					message,
					message,
					message
			);
		}

		if (fallbackMode == FallbackMode.BLOCK) {
			return new ModerationResult(
					true,
					true,
					ModerationCategory.ADVERTISEMENT,
					100,
					plugin.getLanguageManager().getMessage("moderation.reasons.fallback-block"),
					message,
					message,
					"***"
			);
		}

		if (localResult != null) {
			return localResult;
		}

		return new ModerationResult(
				false,
				false,
				ModerationCategory.SAFE,
				0,
				plugin.getLanguageManager().getMessage("moderation.reasons.fallback-local-unavailable"),
				message,
				message,
				message
		);
	}

	private FallbackMode getFallbackMode() {
		String text = plugin.getConfig().getString("ai-moderation.fallback.on-error", "LOCAL");

		try {
			return FallbackMode.valueOf(text.toUpperCase());
		} catch (IllegalArgumentException e) {
			return FallbackMode.LOCAL;
		}
	}
}
