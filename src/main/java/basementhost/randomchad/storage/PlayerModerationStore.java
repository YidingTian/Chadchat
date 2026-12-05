package basementhost.randomchad.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PlayerModerationStore {
	private final MariaDb database;
	private final String group;
	private boolean initialized;

	public PlayerModerationStore(MariaDb database, String group) {
		this.database = database;
		this.group = group;
	}

	private void initialize() throws SQLException {
		if (initialized) {
			return;
		}
		try (var connection = database.connect(); var sql = connection.createStatement()) {
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_moderation_head (
					server_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
					revision BIGINT NOT NULL DEFAULT 0
				) ENGINE=InnoDB
				""");
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_mute (
					server_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					player_uuid CHAR(36) CHARACTER SET ascii NOT NULL, muted_until BIGINT NOT NULL,
					reason TEXT NOT NULL, operator_name VARCHAR(255) NOT NULL,
					PRIMARY KEY (server_group, player_uuid)
				) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
				""");
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_ignore (
					server_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					owner_uuid CHAR(36) CHARACTER SET ascii NOT NULL, target_uuid CHAR(36) CHARACTER SET ascii NOT NULL,
					PRIMARY KEY (server_group, owner_uuid, target_uuid)
				) ENGINE=InnoDB
				""");
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_mute_history (
					server_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, time_text VARCHAR(32) NOT NULL,
					action VARCHAR(16) NOT NULL, player_uuid CHAR(36) CHARACTER SET ascii NOT NULL,
					player_name VARCHAR(255) NOT NULL, duration VARCHAR(128) NOT NULL,
					reason TEXT NOT NULL, operator_name VARCHAR(255) NOT NULL,
					INDEX history_group (server_group, id)
				) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
				""");
		}
		initialized = true;
	}

	public boolean setIgnored(UUID owner, UUID target, boolean ignored) throws SQLException {
		if (owner.equals(target)) {
			return false;
		}
		return change(connection -> {
			String sql = ignored ? """
					INSERT IGNORE INTO chadchat_ignore (server_group, owner_uuid, target_uuid) VALUES (?, ?, ?)
					""" : """
					DELETE FROM chadchat_ignore WHERE server_group = ? AND owner_uuid = ? AND target_uuid = ?
					""";
			try (var query = connection.prepareStatement(sql)) {
				query.setString(1, group);
				query.setString(2, owner.toString());
				query.setString(3, target.toString());
				return query.executeUpdate() != 0;
			}
		});
	}

	public boolean setMute(UUID player, Mute mute, History history, boolean automatic) throws SQLException {
		return change(connection -> {
			if (mute == null || automatic) {
				boolean active = hasActiveMute(connection, player);
				if (mute == null && !active || automatic && active) {
					return false;
				}
			}
			if (mute == null) {
				try (var delete = connection.prepareStatement("""
						DELETE FROM chadchat_mute WHERE server_group = ? AND player_uuid = ?
						""")) {
					delete.setString(1, group);
					delete.setString(2, player.toString());
					delete.executeUpdate();
				}
			} else {
				writeMute(connection, player, mute);
			}
			if (history != null) {
				writeHistory(connection, history);
			}
			return true;
		});
	}

	public boolean importLegacy(Snapshot legacy) throws SQLException {
		return change(connection -> {
			try (var query = connection.prepareStatement("""
					SELECT revision FROM chadchat_moderation_head WHERE server_group = ?
					""")) {
				query.setString(1, group);
				try (var rows = query.executeQuery()) {
					rows.next();
					if (rows.getLong(1) != 0) {
						return false;
					}
				}
			}
			for (var entry : legacy.mutes().entrySet()) {
				writeMute(connection, entry.getKey(), entry.getValue());
			}
			for (History entry : legacy.history()) {
				writeHistory(connection, entry);
			}
			try (var insert = connection.prepareStatement("""
					INSERT INTO chadchat_ignore (server_group, owner_uuid, target_uuid) VALUES (?, ?, ?)
					""")) {
				for (var entry : legacy.ignores().entrySet()) {
					for (UUID target : entry.getValue()) {
						insert.setString(1, group);
						insert.setString(2, entry.getKey().toString());
						insert.setString(3, target.toString());
						insert.addBatch();
					}
				}
				insert.executeBatch();
			}
			return true;
		});
	}

	private boolean hasActiveMute(Connection connection, UUID player) throws SQLException {
		try (var query = connection.prepareStatement("""
				SELECT muted_until FROM chadchat_mute WHERE server_group = ? AND player_uuid = ?
				""")) {
			query.setString(1, group);
			query.setString(2, player.toString());
			try (var rows = query.executeQuery()) {
				if (!rows.next()) {
					return false;
				}
				long until = rows.getLong(1);
				return until == -1 || until > System.currentTimeMillis();
			}
		}
	}

	private void writeMute(Connection connection, UUID uuid, Mute mute) throws SQLException {
		try (var update = connection.prepareStatement("""
				INSERT INTO chadchat_mute (server_group, player_uuid, muted_until, reason, operator_name)
				VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE muted_until = VALUES(muted_until),
					reason = VALUES(reason), operator_name = VALUES(operator_name)
				""")) {
			update.setString(1, group);
			update.setString(2, uuid.toString());
			update.setLong(3, mute.until());
			update.setString(4, mute.reason());
			update.setString(5, mute.operator());
			update.executeUpdate();
		}
	}

	private void writeHistory(Connection connection, History entry) throws SQLException {
		try (var insert = connection.prepareStatement("""
				INSERT INTO chadchat_mute_history (server_group, time_text, action, player_uuid, player_name,
					duration, reason, operator_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""")) {
			insert.setString(1, group);
			insert.setString(2, entry.time());
			insert.setString(3, entry.action());
			insert.setString(4, entry.player().toString());
			insert.setString(5, entry.name());
			insert.setString(6, entry.duration());
			insert.setString(7, entry.reason());
			insert.setString(8, entry.operator());
			insert.executeUpdate();
		}
	}

	private boolean change(MariaDb.Work<Boolean> mutation) throws SQLException {
		initialize();
		return database.transaction(connection -> {
			try (var insert = connection.prepareStatement("""
					INSERT IGNORE INTO chadchat_moderation_head (server_group) VALUES (?)
					"""); var lock = connection.prepareStatement("""
					SELECT revision FROM chadchat_moderation_head WHERE server_group = ? FOR UPDATE
					""")) {
				insert.setString(1, group);
				insert.executeUpdate();
				lock.setString(1, group);
				try (var rows = lock.executeQuery()) {
					rows.next();
				}
			}
			if (!mutation.run(connection)) {
				return false;
			}
			try (var revision = connection.prepareStatement("""
					UPDATE chadchat_moderation_head SET revision = revision + 1 WHERE server_group = ?
					""")) {
				revision.setString(1, group);
				revision.executeUpdate();
			}
			return true;
		});
	}

	public Snapshot read(long knownRevision) throws SQLException {
		initialize();
		return database.transaction(connection -> {
			long revision = 0;
			try (var query = connection.prepareStatement("""
					SELECT revision FROM chadchat_moderation_head WHERE server_group = ? LOCK IN SHARE MODE
					""")) {
				query.setString(1, group);
				try (var rows = query.executeQuery()) {
					if (rows.next()) {
						revision = rows.getLong(1);
					}
				}
			}
			if (revision == knownRevision) {
				return null;
			}
			Map<UUID, Mute> mutes = new HashMap<>();
			try (var query = connection.prepareStatement("""
					SELECT player_uuid, muted_until, reason, operator_name FROM chadchat_mute
					WHERE server_group = ? AND (muted_until = -1 OR muted_until > ?)
					""")) {
				query.setString(1, group);
				query.setLong(2, System.currentTimeMillis());
				try (var rows = query.executeQuery()) {
					while (rows.next()) {
						mutes.put(UUID.fromString(rows.getString(1)),
								new Mute(rows.getLong(2), rows.getString(3), rows.getString(4)));
					}
				}
			}
			Map<UUID, Set<UUID>> ignores = new HashMap<>();
			try (var query = connection.prepareStatement("""
					SELECT owner_uuid, target_uuid FROM chadchat_ignore WHERE server_group = ?
					""")) {
				query.setString(1, group);
				try (var rows = query.executeQuery()) {
					while (rows.next()) {
						ignores.computeIfAbsent(UUID.fromString(rows.getString(1)), key -> new HashSet<>())
								.add(UUID.fromString(rows.getString(2)));
					}
				}
			}
			List<History> history = new ArrayList<>();
			try (var query = connection.prepareStatement("""
					SELECT time_text, action, player_uuid, player_name, duration, reason, operator_name
					FROM chadchat_mute_history WHERE server_group = ? ORDER BY id
					""")) {
				query.setString(1, group);
				try (var rows = query.executeQuery()) {
					while (rows.next()) {
						history.add(new History(rows.getString(1), rows.getString(2), UUID.fromString(rows.getString(3)),
								rows.getString(4), rows.getString(5), rows.getString(6), rows.getString(7)));
					}
				}
			}
			ignores.replaceAll((uuid, targets) -> Set.copyOf(targets));
			return new Snapshot(revision, Map.copyOf(mutes), Map.copyOf(ignores), List.copyOf(history));
		});
	}

	public record Mute(long until, String reason, String operator) {}

	public record History(String time, String action, UUID player, String name, String duration,
						  String reason, String operator) {
		public Map<String, Object> values() {
			return Map.of("time", time, "action", action, "targetUuid", player.toString(), "targetName", name,
					"duration", duration, "reason", reason, "operator", operator);
		}
	}

	public record Snapshot(long revision, Map<UUID, Mute> mutes, Map<UUID, Set<UUID>> ignores, List<History> history) {}
}
