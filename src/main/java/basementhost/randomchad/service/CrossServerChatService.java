package basementhost.randomchad.service;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.CrossServerChatMessage;
import basementhost.randomchad.storage.CrossServerChatStore;
import basementhost.randomchad.util.CrossServerChatComponents;
import net.kyori.adventure.text.Component;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class CrossServerChatService implements AutoCloseable {
	private static final long LIVE_WINDOW = TimeUnit.SECONDS.toNanos(30);
	private final ChadchatPlugin plugin;
	private final CrossServerChatStore store;
	private final String serverId;
	private final int pollMillis;
	private final ScheduledExecutorService worker;
	private final ArrayBlockingQueue<Pending> outgoing = new ArrayBlockingQueue<>(256);
	private final AtomicBoolean deliveryPending = new AtomicBoolean();
	private final AtomicBoolean queueFull = new AtomicBoolean();
	private long cursor = -1;
	private long lastPrune;
	private boolean offline;

	public CrossServerChatService(ChadchatPlugin plugin, CrossServerChatStore store, String serverId, int pollMillis) {
		this.plugin = plugin;
		this.store = store;
		this.serverId = serverId;
		this.pollMillis = pollMillis;
		this.worker = Executors.newSingleThreadScheduledExecutor(task -> {
			Thread thread = new Thread(task, "ChadChat-cross-server-chat");
			thread.setDaemon(true);
			return thread;
		});
	}

	public void start(Consumer<CrossServerChatMessage> deliver) {
		worker.scheduleWithFixedDelay(() -> tick(deliver), 0, pollMillis, TimeUnit.MILLISECONDS);
	}

	public void enqueue(UUID sender, String name, Component displayName, Component body, String plain,
						String formatContext) {
		if (plain.isBlank() || plain.length() > CrossServerChatMessage.MAX_TEXT_LENGTH || worker.isShutdown()) {
			return;
		}

		var message = new CrossServerChatMessage(serverId, sender, name,
				CrossServerChatComponents.encode(displayName, name),
				CrossServerChatComponents.encode(body, plain), plain, formatContext);
		if (!outgoing.offer(new Pending(message, System.nanoTime())) && queueFull.compareAndSet(false, true)) {
			plugin.getLogger().warning("ChadChat cross-server chat is backed up. New messages may stay local.");
		}
	}

	private void tick(Consumer<CrossServerChatMessage> deliver) {
		try {
			if (cursor < 0) {
				// Only messages sent after this server connects belong in live chat.
				cursor = store.head();
			}
			sendPending();
			if (!deliveryPending.get()) {
				var batch = store.receive(cursor, serverId);
				cursor = batch.lastId();
				if (!batch.messages().isEmpty()) {
					deliverOnServerThread(batch, deliver);
				}
			}
			long now = System.nanoTime();
			if (lastPrune == 0 || now - lastPrune >= LIVE_WINDOW) {
				store.pruneExpired();
				lastPrune = now;
			}
			if (offline) {
				plugin.getLogger().info("ChadChat cross-server chat reconnected.");
				offline = false;
			}
		} catch (SQLException e) {
			if (!offline && !worker.isShutdown()) {
				plugin.getLogger().warning("ChadChat cross-server chat unavailable (" + e.getSQLState()
						+ "). Players can still chat locally.");
				offline = true;
			}
		}
	}

	private void sendPending() throws SQLException {
		var pending = new ArrayList<Pending>(64);
		outgoing.drainTo(pending, 64);
		queueFull.set(false);
		long now = System.nanoTime();
		var live = pending.stream().filter(entry -> now - entry.queuedAt() < LIVE_WINDOW)
				.map(Pending::message).toList();
		// Do not retry an uncertain commit. A retried batch could appear twice in chat.
		store.append(live);
	}

	private void deliverOnServerThread(CrossServerChatStore.Batch batch, Consumer<CrossServerChatMessage> deliver) {
		if (!plugin.isEnabled() || worker.isShutdown()) {
			return;
		}
		deliveryPending.set(true);
		long scheduledAt = System.nanoTime();
		try {
			plugin.getServer().getScheduler().runTask(plugin, () -> {
				try {
					if (System.nanoTime() - scheduledAt < LIVE_WINDOW) {
						batch.messages().forEach(deliver);
					}
				} finally {
					deliveryPending.set(false);
				}
			});
		} catch (IllegalPluginAccessException e) {
			deliveryPending.set(false);
		}
	}

	@Override
	public void close() {
		worker.shutdownNow();
		outgoing.clear();
	}

	private record Pending(CrossServerChatMessage message, long queuedAt) {}
}
