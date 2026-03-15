package basementhost.randomchad;

import org.bukkit.plugin.java.JavaPlugin;

//TIP To <b>Run</b> code, press <shortcut actionId="Run"/> or
// click the <icon src="AllIcons.Actions.Execute"/> icon in the gutter.
public final class ChadchatPlugin extends JavaPlugin {
	private ChatRateLimiter chatRateLimiter;
	private LanguageManager languageManager;
	private MuteManager muteManager;
	@Override
	public void onEnable() {
		getLogger().info("Chadchat 插件已启用！");
		// Default Config & lang files
		saveDefaultConfig();
		this.languageManager = new LanguageManager(this);
		this.languageManager.loadLanguage();
		// ChatListener
		this.chatRateLimiter = new ChatRateLimiter(this);
		// Mutemanager
		this.muteManager = new MuteManager(this);
		getServer().getPluginManager().registerEvents(new ChatListener(this), this);
		getServer().getPluginManager().registerEvents(new CommandListener(this), this);
		// commands
		if (getCommand("chadchat") != null) {
			getCommand("chadchat").setExecutor(new ChadchatCommand(this));
			getCommand("chadchat").setTabCompleter(new ChadchatTabCompleter());
		}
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
}