package basementhost.randomchad.storage;

import basementhost.randomchad.model.TranslationProfile;

import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

public final class TranslationProfileStore {
	private final MariaDb database;
	private final String group;
	private boolean initialized;

	public TranslationProfileStore(MariaDb database, String group) {
		this.database = database;
		this.group = group;
	}

	public synchronized <T> T edit(UUID player, Supplier<TranslationProfile> seed,
								  Function<TranslationProfile, T> operation) throws SQLException {
		initialize();
		return database.transaction(connection -> {
			try (var insert = connection.prepareStatement("""
					INSERT INTO chadchat_translation_profile (server_group, player_uuid)
					VALUES (?, ?) ON DUPLICATE KEY UPDATE player_uuid = VALUES(player_uuid)
					""")) {
				insert.setString(1, group);
				insert.setString(2, player.toString());
				insert.executeUpdate();
			}

			TranslationProfile profile;
			try (var query = connection.prepareStatement("""
					SELECT target_language, remaining_quota, initial_quota, last_refill
					FROM chadchat_translation_profile WHERE server_group = ? AND player_uuid = ? FOR UPDATE
					""")) {
				query.setString(1, group);
				query.setString(2, player.toString());
				try (var rows = query.executeQuery()) {
					rows.next();
					String targetLanguage = rows.getString(1);
					profile = targetLanguage == null ? seed.get() : new TranslationProfile(
							player, targetLanguage, rows.getInt(2), rows.getBoolean(3), rows.getLong(4));
				}
			}

			T result = operation.apply(profile);
			try (var update = connection.prepareStatement("""
					UPDATE chadchat_translation_profile
					SET target_language = ?, remaining_quota = ?, initial_quota = ?, last_refill = ?
					WHERE server_group = ? AND player_uuid = ?
					""")) {
				update.setString(1, profile.getTargetLanguage());
				update.setInt(2, profile.getRemainingQuota());
				update.setBoolean(3, profile.hasReceivedInitialQuota());
				update.setLong(4, profile.getLastRefillTimestamp());
				update.setString(5, group);
				update.setString(6, player.toString());
				update.executeUpdate();
			}
			return result;
		});
	}

	private void initialize() throws SQLException {
		if (initialized) {
			return;
		}
		try (var connection = database.connect(); var sql = connection.createStatement()) {
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_translation_profile (
					server_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					player_uuid CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					target_language VARCHAR(64) CHARACTER SET utf8mb4 NULL,
					remaining_quota INT NOT NULL DEFAULT 0, initial_quota BOOLEAN NOT NULL DEFAULT FALSE,
					last_refill BIGINT NOT NULL DEFAULT 0, PRIMARY KEY (server_group, player_uuid)
				) ENGINE=InnoDB
				""");
		}
		initialized = true;
	}
}
