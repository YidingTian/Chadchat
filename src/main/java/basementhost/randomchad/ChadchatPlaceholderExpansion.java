package basementhost.randomchad;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
// PAPI expansion
public class ChadchatPlaceholderExpansion extends PlaceholderExpansion {
	private final ChadchatPlugin plugin;
	public ChadchatPlaceholderExpansion(ChadchatPlugin plugin) {
		this.plugin = plugin;
	}
	@Override
	public @NotNull String getIdentifier() {
		return "chadchat";
	}
	@Override
	public @NotNull String getAuthor() {
		return "YourName";
	}
	@Override
	public @NotNull String getVersion() {
		return plugin.getPluginMeta().getVersion();
	}
	@Override
	public boolean persist() {
		return true;
	}
	@Override
	public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
		if (player == null) {
			return "";
		}
		if (params.equalsIgnoreCase("mute_prefix")) {
			return plugin.getMuteDisplayManager().getMutePrefix(player);
		}
		return null;
	}
}