package basementhost.randomchad;

import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public final class ChadchatPlugin extends JavaPlugin {
	private ChatRateLimiter chatRateLimiter;
	private LanguageManager languageManager;
	private MuteManager muteManager;
	private MuteDisplayManager muteDisplayManager;
	private BukkitTask muteRefreshTask;
	private HistoryManager historyManager;
	@Override
	public void onEnable() {
		getLogger().info("Chadchat 插件已启用！");
		// Default Config & lang files
		saveDefaultConfig();
		this.languageManager = new LanguageManager(this);
		this.languageManager.loadLanguage();
		// ChatListener
		this.chatRateLimiter = new ChatRateLimiter(this);
		// Mute Manager
		this.muteManager = new MuteManager(this);
		this.muteDisplayManager = new MuteDisplayManager(this);
		this.historyManager = new HistoryManager(this);
		getServer().getPluginManager().registerEvents(new ChatListener(this), this);
		getServer().getPluginManager().registerEvents(new CommandListener(this), this);
		getServer().getPluginManager().registerEvents(new PlayerJoinListener(this), this);
		// commands
		if (getCommand("chadchat") != null) {
			getCommand("chadchat").setExecutor(new ChadchatCommand(this));
			getCommand("chadchat").setTabCompleter(new ChadchatTabCompleter());
		}
		if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
			new ChadchatPlaceholderExpansion(this).register();
			getLogger().info("已成功注册 PlaceholderAPI 占位符。");
		}
		this.muteDisplayManager.refreshAllOnlinePlayers();
		restartMuteRefreshTask();
		getLogger().info("Chadchat 插件已启用！");
	}
	@Override
	public void onDisable() {
		if (muteRefreshTask != null) {
			muteRefreshTask.cancel();
		}
		getLogger().info("Chadchat 插件已禁用！");
	}
	public ChatRateLimiter getChatRateLimiter() {
		return chatRateLimiter;
	}
	public LanguageManager getLanguageManager() {
		return languageManager;
	}
	public MuteManager getMuteManager() {
		return muteManager;
	}
	public MuteDisplayManager getMuteDisplayManager() {
		return muteDisplayManager;
	}
	public HistoryManager getHistoryManager() {
		return historyManager;
	}
	public void restartMuteRefreshTask() {
		if (muteRefreshTask != null) {
			muteRefreshTask.cancel();
		}
		int intervalSeconds = Math.max(1, getConfig().getInt("mute.refresh-interval-seconds", 5));
		long intervalTicks = intervalSeconds * 20L;
		muteRefreshTask = new MuteRefreshTask(this).runTaskTimer(this, intervalTicks, intervalTicks);
	}
}