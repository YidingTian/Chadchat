package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.storage.ConfigSyncStore;
import basementhost.randomchad.storage.MariaDb;
import basementhost.randomchad.storage.SharedConfig;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class ConfigSyncService implements AutoCloseable {
	private final ChadchatPlugin plugin;
	private final ConfigSyncStore store;
	private final SharedConfig schema;
	private final Path cache;
	private final int pollSeconds;
	private final ScheduledExecutorService worker;
	private volatile Candidate localCandidate;
	private YamlConfiguration lastValidLocal;
	private volatile Applied applied = new Applied(0, null);
	private volatile Status status = new Status(null, 0, "starting");
	private long seenVersion;
	private boolean reportedOffline;
	private long rejectedVersion = -1;

	public ConfigSyncService(ChadchatPlugin plugin, ConfigSyncStore store, SharedConfig schema,
							 Path cache, int pollSeconds) {
		this.plugin = plugin;
		this.store = store;
		this.schema = schema;
		this.cache = cache;
		this.pollSeconds = pollSeconds;
		this.lastValidLocal = schema.decode(schema.capture(new YamlConfiguration()));
		this.worker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "ChadChat-config-sync");
			thread.setDaemon(true);
			return thread;
		});
	}

	public void loadCache() {
		if (!Files.isRegularFile(cache)) {
			return;
		}
		try {
			String text = Files.readString(cache);
			int newline = text.indexOf('\n');
			long version = Long.parseLong(text.substring(0, newline));
			if (version <= 0) {
				throw new IllegalArgumentException("Invalid cached version");
			}
			applied = new Applied(version, schema.decode(text.substring(newline + 1)));
			seenVersion = version;
		} catch (IOException | RuntimeException e) {
			plugin.getLogger().warning("Could not use the cached ChadChat configuration.");
		}
	}

	public void useLocalConfig(YamlConfiguration local) {
		try {
			String payload = schema.capture(local);
			lastValidLocal = schema.decode(payload);
			localCandidate = new Candidate(payload, digest(payload));
		} catch (IllegalArgumentException e) {
			localCandidate = null;
			plugin.getLogger().warning("ChadChat configuration will not be published. " + e.getMessage());
		}
	}

	public void start() {
		worker.scheduleWithFixedDelay(() -> {
			try {
				poll(false);
			} catch (SQLException | RuntimeException e) {
				reportFailure(e);
			}
		}, 0L, pollSeconds, TimeUnit.SECONDS);
	}

	public Status status() {
		return status;
	}

	public YamlConfiguration effectiveConfig(YamlConfiguration local) {
		YamlConfiguration snapshot = applied.snapshot();
		return schema.overlay(local, snapshot == null ? lastValidLocal : snapshot);
	}

	public void publish(Consumer<Operation> reply) {
		submit(() -> poll(true), reply);
	}

	public void rollback(long oldVersion, Consumer<Operation> reply) {
		submit(() -> store.rollback(oldVersion, schema::decode), reply);
	}

	private void submit(Update update, Consumer<Operation> reply) {
		worker.execute(() -> {
			Operation result;
			try {
				result = new Operation(update.run(), null);
			} catch (IllegalArgumentException e) {
				result = new Operation(0, e.getMessage());
			} catch (SQLException e) {
				reportFailure(e);
				result = new Operation(0, null);
			}
			Operation response = result;
			onMain(() -> reply.accept(response));
		});
	}

	private long poll(boolean manual) throws SQLException {
		Candidate candidate = localCandidate;
		if (manual && candidate == null) {
			throw new IllegalArgumentException("No valid local snapshot");
		}
		var update = store.poll(seenVersion, candidate == null ? null : candidate.payload(),
				candidate == null ? null : candidate.digest(), manual);
		if (reportedOffline) {
			reportedOffline = false;
			plugin.getLogger().info("ChadChat config sync reconnected.");
		}
		if (update.version() > seenVersion) {
			try {
				YamlConfiguration decoded = schema.decode(update.payload());
				long version = update.version();
				saveCache(version, update.payload());
				onMain(() -> {
					if (version < applied.version()) {
						return;
					}
					applied = new Applied(version, decoded);
					plugin.applySharedConfiguration();
					plugin.getLogger().info("Applied ChadChat configuration version " + version + ".");
				});
				status = new Status(update.leader(), update.version(), "connected");
			} catch (IllegalArgumentException e) {
				plugin.getLogger().warning("Rejected ChadChat configuration version " + update.version()
						+ ". " + e.getMessage());
				rejectedVersion = update.version();
				status = new Status(update.leader(), update.version(), "rejected");
			}
			seenVersion = update.version();
		} else {
			String state = update.version() < seenVersion || update.version() == rejectedVersion ? "rejected" : "connected";
			status = new Status(update.leader(), update.version(), state);
		}
		return update.version();
	}

	private void reportFailure(Exception e) {
		if (worker.isShutdown()) {
			return;
		}
		if (e instanceof SQLException sql && MariaDb.isDeadlock(sql)) {
			plugin.getLogger().warning("ChadChat config sync is busy after deadlock retries. Retaining current settings.");
			return;
		}
		if (!reportedOffline) {
			reportedOffline = true;
			String detail = e instanceof SQLException sql ? sql.getSQLState() : e.getClass().getSimpleName();
			if (e instanceof IllegalArgumentException) {
				detail = e.getMessage();
			}
			plugin.getLogger().warning("ChadChat config sync unavailable (" + detail + "). Retaining current settings.");
		}
		status = new Status(status.leader(), status.version(), "offline");
	}

	private void saveCache(long version, String payload) {
		Path temporary = cache.resolveSibling(cache.getFileName() + ".tmp");
		try {
			Files.createDirectories(cache.getParent());
			Files.writeString(temporary, version + "\n" + payload, StandardCharsets.UTF_8);
			Files.move(temporary, cache, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			plugin.getLogger().warning("Could not persist the last valid ChadChat configuration.");
		}
	}

	private void onMain(Runnable task) {
		if (plugin.isEnabled() && !worker.isShutdown()) {
			plugin.getServer().getScheduler().runTask(plugin, task);
		}
	}

	public long appliedVersion() {
		return applied.version();
	}

	public static String digest(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public void close() {
		worker.shutdownNow();
	}

	@FunctionalInterface
	private interface Update {
		long run() throws SQLException;
	}

	private record Candidate(String payload, String digest) {}

	private record Applied(long version, YamlConfiguration snapshot) {}

	public record Status(String leader, long version, String state) {}

	public record Operation(long version, String error) {}
}
