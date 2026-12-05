package basementhost.randomchad.storage;

import java.net.URI;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

public final class MariaDb {
	private final String url;
	private final Properties properties;
	private volatile Driver driver;

	public MariaDb(String host, int port, String database, String user, String password, String sslMode) {
		if (host.startsWith("[") && host.endsWith("]")) {
			host = host.substring(1, host.length() - 1);
		}
		if (port < 1 || port > 65535 || !database.matches("[A-Za-z0-9_-]{1,64}")
				|| !host.matches("[A-Za-z0-9.:%_-]+") || user.isBlank()) {
			throw new IllegalArgumentException("Invalid mysql_settings host, port, database or user");
		}
		String address = host.contains(":") ? "[" + host + "]" : host;
		URI uri = URI.create("mariadb://" + address + ":" + port + "/" + database);
		if (uri.getHost() == null || uri.getPort() != port) {
			throw new IllegalArgumentException("Invalid mysql_settings host or port");
		}

		url = "jdbc:" + uri.toASCIIString();
		properties = new Properties();
		properties.setProperty("user", user);
		properties.setProperty("password", password);
		properties.setProperty("sslMode", sslMode);
		properties.setProperty("connectTimeout", "3000");
		properties.setProperty("socketTimeout", "5000");
	}

	public Connection connect() throws SQLException {
		Driver connector = driver;
		if (connector == null) {
			try {
				connector = (Driver) Class.forName("org.mariadb.jdbc.Driver").getConstructor().newInstance();
				driver = connector;
			} catch (ReflectiveOperationException | LinkageError e) {
				throw new SQLException("MariaDB Connector/J failed to load", e);
			}
		}
		return connector.connect(url, properties);
	}

	public <T> T transaction(Work<T> work) throws SQLException {
		try (Connection connection = connect()) {
			connection.setAutoCommit(false);
			try {
				T result = work.run(connection);
				connection.commit();
				return result;
			} catch (SQLException | RuntimeException e) {
				try {
					connection.rollback();
				} catch (SQLException rollbackError) {
					e.addSuppressed(rollbackError);
				}
				throw e;
			}
		}
	}

	@FunctionalInterface
	public interface Work<T> {
		T run(Connection connection) throws SQLException;
	}
}
