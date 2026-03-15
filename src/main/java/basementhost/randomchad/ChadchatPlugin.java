package basementhost.randomchad;

import org.bukkit.plugin.java.JavaPlugin;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public final class ChadchatPlugin extends JavaPlugin {
	private ChatRateLimiter chatRateLimiter;
	private LanguageManager languageManager;
	private MuteManager muteManager;
	private MuteDisplayManager muteDisplayManager;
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
	}
	@Override
	public void onDisable() {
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
}