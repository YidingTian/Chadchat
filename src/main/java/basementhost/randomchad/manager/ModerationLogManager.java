package basementhost.randomchad.manager;

import basementhost.randomchad.ChadchatPlugin;
import basementhost.randomchad.model.ModerationResult;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class ModerationLogManager {

	private final ChadchatPlugin plugin;
	private final File logFile;
	private final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	public ModerationLogManager(ChadchatPlugin plugin) {
		this.plugin = plugin;
		this.logFile = new File(plugin.getDataFolder(), "moderation-history.log");

		try {
			if (!plugin.getDataFolder().exists()) {
				plugin.getDataFolder().mkdirs();
			}

			if (!logFile.exists()) {
				logFile.createNewFile();
			}
		} catch (IOException e) {
			plugin.getLogger().severe("Failed to create moderation log file: " + e.getMessage());
		}
	}

	public void log(Player player, ModerationResult result) {
		String time = LocalDateTime.now().format(timeFormatter);

		String line = time
				+ " | player=" + player.getName()
				+ " | uuid=" + player.getUniqueId()
				+ " | category=" + result.getCategory()
				+ " | score=" + result.getScore()
				+ " | reason=" + sanitize(result.getReason())
				+ " | original=" + sanitize(result.getOriginalMessage())
				+ System.lineSeparator();

		try (FileWriter writer = new FileWriter(logFile, true)) {
			writer.write(line);
		} catch (IOException e) {
			plugin.getLogger().severe("Failed to write moderation log: " + e.getMessage());
		}
	}

	private String sanitize(String text) {
		if (text == null) {
			return "";
		}
		return text.replace("\n", "\\n").replace("\r", "\\r");
	}
}