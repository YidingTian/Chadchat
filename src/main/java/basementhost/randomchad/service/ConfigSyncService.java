package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.storage.ConfigSyncStore;
import basementhost.randomchad.storage.MariaDb;
import basementhost.randomchad.storage.ManagedConfig;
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
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class ConfigSyncService implements AutoCloseable {
	private static final String MANAGED_CACHE_HEADER = "# chadchat-managed-v1 ";
	private final ChadchatPlugin plugin;
	private final ConfigSyncStore store;
	private final SharedConfig schema;
	private final Path cache;
	private final int pollSeconds;
	private final ScheduledExecutorService worker;
	private volatile Candidate localCandidate;
	private YamlConfiguration lastValidLocal;
	private volatile Applied applied = new Applied(0, null, ManagedConfig.decode(null));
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
			String payload = text.substring(newline + 1);
			boolean hasManagedHeader = payload.startsWith(MANAGED_CACHE_HEADER);
			String managedPayload = null;
			if (hasManagedHeader) {
				int headerEnd = payload.indexOf('\n');
				String base64 = payload.substring(MANAGED_CACHE_HEADER.length(), headerEnd);
				if (!base64.isEmpty()) {
					managedPayload = new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
				}
				payload = payload.substring(headerEnd + 1);
			}
			applied = new Applied(version, schema.decode(payload), ManagedConfig.decode(managedPayload));
			// A cache written by an earlier plugin may have missed the managed part of this version.
			seenVersion = hasManagedHeader ? version : version - 1;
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
		Applied current = applied;
		YamlConfiguration merged = schema.overlay(local, current.snapshot() == null ? lastValidLocal : current.snapshot());
		current.managed().settings().forEach(merged::set);
		return merged;
	}

	public boolean usesAiGateway() {
		return Boolean.TRUE.equals(applied.managed().settings().get("ai-gateway.enabled"));
	}

	public List<ManagedConfig.WordList> managedWordLists() {
		return applied.managed().wordLists();
	}

	public void publish(Consumer<Operation> reply) {
		submit(() -> poll(true), reply);
	}

	public void rollback(long oldVersion, Consumer<Operation> reply) {
		submit(() -> store.rollback(oldVersion, (payload, managedPayload) -> {
			schema.decode(payload);
			if (Boolean.TRUE.equals(ManagedConfig.decode(managedPayload).settings().get("ai-gateway.enabled"))) {
				throw new IllegalArgumentException("Restore AI gateway settings from ChadChatVelocity");
			}
		}), reply);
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
		if (update.version() > seenVersion && update.version() >= applied.version()) {
			try {
				YamlConfiguration decoded = schema.decode(update.payload());
				ManagedConfig managed = ManagedConfig.decode(update.managedPayload());
				long version = update.version();
				saveCache(version, update.payload(), update.managedPayload());
				onMain(() -> {
					if (version < applied.version()) {
						return;
					}
					applied = new Applied(version, decoded, managed);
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
			boolean rejected = update.version() < Math.max(seenVersion, applied.version())
					|| update.version() == rejectedVersion;
			String state = rejected ? "rejected" : "connected";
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

	private void saveCache(long version, String payload, String managedPayload) {
		Path temporary = cache.resolveSibling(cache.getFileName() + ".tmp");
		try {
			Files.createDirectories(cache.getParent());
			String encoded = managedPayload == null ? ""
					: Base64.getEncoder().encodeToString(managedPayload.getBytes(StandardCharsets.UTF_8));
			// Earlier versions read the original YAML and ignore the extension comment.
			Files.writeString(temporary, version + "\n" + MANAGED_CACHE_HEADER + encoded + "\n" + payload,
					StandardCharsets.UTF_8);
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

	private record Applied(long version, YamlConfiguration snapshot, ManagedConfig managed) {}

	public record Status(String leader, long version, String state) {}

	public record Operation(long version, String error) {}
}
