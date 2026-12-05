package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.storage.PlayerModerationStore;

import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class PlayerModerationStorage implements AutoCloseable {
	private final ChadchatPlugin plugin;
	private final PlayerModerationStore store;
	private final int pollSeconds;
	private final ScheduledExecutorService worker;
	private final Semaphore pendingWrites = new Semaphore(128);
	private volatile PlayerModerationStore.Snapshot snapshot;
	private boolean reportedOffline;

	public PlayerModerationStorage(ChadchatPlugin plugin, PlayerModerationStore store, int pollSeconds) {
		this.plugin = plugin;
		this.store = store;
		this.pollSeconds = pollSeconds;
		this.worker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "ChadChat-moderation-storage");
			thread.setDaemon(true);
			return thread;
		});
	}

	public void start(PlayerModerationStore.Snapshot legacy) {
		worker.scheduleWithFixedDelay(new Runnable() {
			private boolean importPending = legacy != null;

			@Override
			public void run() {
				try {
					if (importPending) {
						boolean imported = store.importLegacy(legacy);
						importPending = false;
						plugin.getLogger().info(imported ? "Imported legacy ChadChat moderation data."
								: "ChadChat moderation import skipped because the group already has data.");
					}
					refresh();
				} catch (SQLException | IllegalArgumentException e) {
					reportOffline();
				}
			}
		}, 0, pollSeconds, TimeUnit.SECONDS);
	}

	public PlayerModerationStore.Snapshot snapshot() {
		return snapshot;
	}

	public void setIgnored(UUID owner, UUID target, boolean ignored, Consumer<Boolean> complete, Runnable failed) {
		execute(() -> store.setIgnored(owner, target, ignored), complete, failed);
	}

	public void setMute(UUID player, PlayerModerationStore.Mute mute, PlayerModerationStore.History history,
						boolean automatic, Consumer<Boolean> complete, Runnable failed) {
		execute(() -> store.setMute(player, mute, history, automatic), complete, failed);
	}

	private void execute(Write write, Consumer<Boolean> complete, Runnable failed) {
		if (!pendingWrites.tryAcquire()) {
			failed.run();
			return;
		}
		worker.execute(() -> {
			try {
				boolean changed = write.run();
				try {
					refresh();
				} catch (SQLException | IllegalArgumentException e) {
					reportOffline();
				}
				onMain(() -> complete.accept(changed));
			} catch (SQLException e) {
				reportOffline();
				onMain(failed);
			} finally {
				pendingWrites.release();
			}
		});
	}

	private void refresh() throws SQLException {
		PlayerModerationStore.Snapshot latest = store.read(snapshot == null ? -1 : snapshot.revision());
		if (latest != null) {
			snapshot = latest;
			onMain(() -> plugin.getMuteDisplayManager().refreshAllOnlinePlayers());
		}
		reportedOffline = false;
	}

	private void reportOffline() {
		if (!reportedOffline) {
			reportedOffline = true;
			plugin.getLogger().warning("ChadChat moderation storage is unavailable. Keeping the last read records.");
		}
	}

	private void onMain(Runnable task) {
		if (plugin.isEnabled() && !worker.isShutdown()) {
			plugin.getServer().getScheduler().runTask(plugin, task);
		}
	}

	@Override
	public void close() {
		worker.shutdownNow();
	}

	@FunctionalInterface
	private interface Write {
		boolean run() throws SQLException;
	}
}
