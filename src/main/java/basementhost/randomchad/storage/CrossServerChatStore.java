package basementhost.randomchad.storage;

import basementhost.randomchad.model.CrossServerChatMessage;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CrossServerChatStore {
	private static final int BATCH_SIZE = 128;
	private final MariaDb database;
	private final String group;
	private boolean initialized;

	public CrossServerChatStore(MariaDb database, String group) {
		this.database = database;
		this.group = group;
	}

	private void initialize() throws SQLException {
		if (initialized) {
			return;
		}
		try (var connection = database.connect(); var sql = connection.createStatement()) {
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_chat_head (
					chat_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
					last_id BIGINT NOT NULL DEFAULT 0
				) ENGINE=InnoDB
				""");
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_chat_message (
					chat_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					id BIGINT NOT NULL,
					origin VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					sender_uuid CHAR(36) CHARACTER SET ascii NOT NULL,
					sender_name VARCHAR(64) NOT NULL,
					display_name MEDIUMTEXT NOT NULL,
					body MEDIUMTEXT NOT NULL,
					plain_text TEXT NOT NULL,
					created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
					PRIMARY KEY (chat_group, id),
					INDEX chadchat_chat_created (chat_group, created_at)
				) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
				""");
			sql.executeUpdate("""
				CREATE TABLE IF NOT EXISTS chadchat_chat_format (
					chat_group VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
					id BIGINT NOT NULL,
					placeholder_values MEDIUMTEXT NOT NULL,
					PRIMARY KEY (chat_group, id),
					CONSTRAINT chadchat_chat_format_message
						FOREIGN KEY (chat_group, id) REFERENCES chadchat_chat_message (chat_group, id)
						ON DELETE CASCADE
				) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
				""");
		}
		initialized = true;
	}

	public long head() throws SQLException {
		initialize();
		try (var connection = database.connect(); var sql = connection.prepareStatement("""
				SELECT last_id FROM chadchat_chat_head WHERE chat_group = ?
				""")) {
			sql.setString(1, group);
			try (var rows = sql.executeQuery()) {
				return rows.next() ? rows.getLong(1) : 0;
			}
		}
	}

	public void append(List<CrossServerChatMessage> messages) throws SQLException {
		if (messages.isEmpty()) {
			return;
		}
		initialize();
		database.transaction(connection -> {
			try (var create = connection.prepareStatement("""
					INSERT INTO chadchat_chat_head (chat_group) VALUES (?)
					ON DUPLICATE KEY UPDATE last_id = last_id
					""")) {
				create.setString(1, group);
				create.executeUpdate();
			}

			long id;
			try (var lock = connection.prepareStatement("""
					SELECT last_id FROM chadchat_chat_head WHERE chat_group = ? FOR UPDATE
					""")) {
				lock.setString(1, group);
				try (var rows = lock.executeQuery()) {
					rows.next();
					id = rows.getLong(1);
				}
			}

			// Allocate IDs while holding the group lock so delivery order follows commit order.
			try (var insert = connection.prepareStatement("""
					INSERT INTO chadchat_chat_message (chat_group, id, origin, sender_uuid, sender_name,
						display_name, body, plain_text) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
					"""); var insertFormat = connection.prepareStatement("""
					INSERT INTO chadchat_chat_format (chat_group, id, placeholder_values) VALUES (?, ?, ?)
					""")) {
				for (CrossServerChatMessage message : messages) {
					id = Math.incrementExact(id);
					insert.setString(1, group);
					insert.setLong(2, id);
					insert.setString(3, message.origin());
					insert.setString(4, message.senderId().toString());
					insert.setString(5, message.senderName());
					insert.setString(6, message.displayName());
					insert.setString(7, message.body());
					insert.setString(8, message.plainText());
					insert.addBatch();
					if (message.formatContext() != null) {
						insertFormat.setString(1, group);
						insertFormat.setLong(2, id);
						insertFormat.setString(3, message.formatContext());
						insertFormat.addBatch();
					}
				}
				insert.executeBatch();
				insertFormat.executeBatch();
			}

			try (var update = connection.prepareStatement("""
					UPDATE chadchat_chat_head SET last_id = ? WHERE chat_group = ?
					""")) {
				update.setLong(1, id);
				update.setString(2, group);
				update.executeUpdate();
			}
			return null;
		});
	}

	public Batch receive(long afterId, String localServer) throws SQLException {
		initialize();
		List<CrossServerChatMessage> incoming = new ArrayList<>();
		long lastId = afterId;
		try (var connection = database.connect(); var sql = connection.prepareStatement("""
				SELECT m.id, m.origin, m.sender_uuid, m.sender_name, m.display_name, m.body, m.plain_text,
					f.placeholder_values
				FROM chadchat_chat_message m LEFT JOIN chadchat_chat_format f
					ON f.chat_group = m.chat_group AND f.id = m.id
				WHERE m.chat_group = ? AND m.id > ?
					AND m.created_at >= TIMESTAMPADD(SECOND, -30, CURRENT_TIMESTAMP(6))
				ORDER BY m.id LIMIT ?
				""")) {
			sql.setString(1, group);
			sql.setLong(2, afterId);
			sql.setInt(3, BATCH_SIZE);
			try (var rows = sql.executeQuery()) {
				while (rows.next()) {
					lastId = rows.getLong(1);
					String origin = rows.getString(2);
					if (localServer.equals(origin)) {
						continue;
					}
					try {
						incoming.add(new CrossServerChatMessage(origin, UUID.fromString(rows.getString(3)),
								rows.getString(4), rows.getString(5), rows.getString(6), rows.getString(7), rows.getString(8)));
					} catch (IllegalArgumentException ignored) {
						// Skip damaged rows and advance the cursor to keep the relay moving.
					}
				}
			}
		}
		return new Batch(lastId, List.copyOf(incoming));
	}

	public void pruneExpired() throws SQLException {
		initialize();
		try (var connection = database.connect(); var sql = connection.prepareStatement("""
				DELETE FROM chadchat_chat_message
				WHERE chat_group = ? AND created_at < TIMESTAMPADD(SECOND, -120, CURRENT_TIMESTAMP(6))
				""")) {
			sql.setString(1, group);
			sql.executeUpdate();
		}
	}

	public record Batch(long lastId, List<CrossServerChatMessage> messages) {}
}
