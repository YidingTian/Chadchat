package basementhost.randomchad.util;

import java.text.SimpleDateFormat;
import java.util.Date;
//handle time for the mute based on ms
public class TimeUtil {
	public static long parseDurationToMillis(String input) {
		input = input.toLowerCase();
		if (input.equals("permanent")) {
			return -1;
		}
		if (input.length() < 2) {
			return -2;
		}
		String numberPart = input.substring(0, input.length() - 1);
		char unit = input.charAt(input.length() - 1);
		long value;
		try {
			value = Long.parseLong(numberPart);
		} catch (NumberFormatException e) {
			return -2;
		}
		return switch (unit) {
			case 's' -> value * 1000L;
			case 'm' -> value * 60 * 1000L;
			case 'h' -> value * 60 * 60 * 1000L;
			case 'd' -> value * 24 * 60 * 60 * 1000L;
			default -> -2;
		};
	}
	public static String formatRemainingTime(long millis) {
		long totalSeconds = millis / 1000;
		long days = totalSeconds / 86400;
		long hours = (totalSeconds % 86400) / 3600;
		long minutes = (totalSeconds % 3600) / 60;
		long seconds = totalSeconds % 60;
		if (days > 0) {
			return days + "d " + hours + "h";
		}
		if (hours > 0) {
			return hours + "h " + minutes + "m";
		}
		if (minutes > 0) {
			return minutes + "m " + seconds + "s";
		}
		return seconds + "s";
	}
	public static String formatTimestamp(long timestampMillis) {
		SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		return format.format(new Date(timestampMillis));
	}
}
