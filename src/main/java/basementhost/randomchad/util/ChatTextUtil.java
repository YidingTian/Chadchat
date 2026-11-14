package basementhost.randomchad.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;

public final class ChatTextUtil {

	private static final MiniMessage FORMAT_PARSER = MiniMessage.miniMessage();
	private static final MiniMessage COLOR_PARSER = MiniMessage.builder()
			.tags(TagResolver.resolver(
					StandardTags.color(), StandardTags.decorations(), StandardTags.reset(),
					StandardTags.gradient(), StandardTags.rainbow(), StandardTags.transition()
			))
			.build();
	private static final String[] LEGACY_COLORS = {
			"black", "dark_blue", "dark_green", "dark_aqua",
			"dark_red", "dark_purple", "gold", "gray",
			"dark_gray", "blue", "green", "aqua",
			"red", "light_purple", "yellow", "white"
	};

	private ChatTextUtil() {
	}

	// Only server-owned templates use all MiniMessage tags and component placeholders.
	public static Component parseFormat(String text, TagResolver... placeholders) {
		return FORMAT_PARSER.deserialize(normalizeLegacyCodes(text), placeholders);
	}

	// Names and prefixes accept visual formatting without creating raw click/hover actions.
	public static Component parseColors(String text) {
		return COLOR_PARSER.deserialize(normalizeLegacyCodes(text));
	}

	// Preserve existing styles, events and non-text components instead of flattening the name.
	public static Component parseColors(Component original) {
		if (original == null) {
			return Component.empty();
		}

		Component result;
		if (original instanceof TextComponent text) {
			result = parseColors(text.content());
			result = result.style(result.style().merge(
					original.style(), Style.Merge.Strategy.IF_ABSENT_ON_TARGET
			));
		} else {
			result = original.children(java.util.List.of());
		}
		for (Component child : original.children()) {
			result = result.append(parseColors(child));
		}
		return result;
	}

	private static String normalizeLegacyCodes(String text) {
		if (text == null || text.isEmpty()) {
			return "";
		}

		StringBuilder output = new StringBuilder(text.length());
		for (int index = 0; index < text.length();) {
			char current = text.charAt(index);
			if (current == '<') {
				int tagEnd = findTagEnd(text, index);
				if (tagEnd >= 0) {
					// Leave quoted tag arguments, including URL query strings, intact.
					output.append(text, index, tagEnd + 1);
					index = tagEnd + 1;
					continue;
				}
			}
			if ((current == '&' || current == '\u00a7') && index + 1 < text.length()) {
				char code = Character.toLowerCase(text.charAt(index + 1));
				if (code == '#' && isHexColor(text, index + 2)) {
					output.append("<reset><#").append(text, index + 2, index + 8).append('>');
					index += 8;
					continue;
				}
				if (code == 'x' && isRepeatedHexColor(text, index)) {
					output.append("<reset><#");
					for (int digit = 0; digit < 6; digit++) {
						output.append(text.charAt(index + 3 + digit * 2));
					}
					output.append('>');
					index += 14;
					continue;
				}
				int colorIndex = Character.digit(code, 16);
				if (colorIndex >= 0) {
					output.append("<reset><").append(LEGACY_COLORS[colorIndex]).append('>');
					index += 2;
					continue;
				}
				String decoration = switch (code) {
					case 'k' -> "<obfuscated>";
					case 'l' -> "<bold>";
					case 'm' -> "<strikethrough>";
					case 'n' -> "<underlined>";
					case 'o' -> "<italic>";
					case 'r' -> "<reset>";
					default -> null;
				};
				if (decoration != null) {
					output.append(decoration);
					index += 2;
					continue;
				}
			}
			output.append(current);
			index++;
		}
		return output.toString();
	}

	private static boolean isHexColor(String text, int start) {
		if (start + 6 > text.length()) {
			return false;
		}
		for (int digit = 0; digit < 6; digit++) {
			if (Character.digit(text.charAt(start + digit), 16) < 0) {
				return false;
			}
		}
		return true;
	}

	private static boolean isRepeatedHexColor(String text, int start) {
		if (start + 14 > text.length()) {
			return false;
		}
		for (int digit = 0; digit < 6; digit++) {
			int markerIndex = start + 2 + digit * 2;
			char marker = text.charAt(markerIndex);
			if ((marker != '&' && marker != '\u00a7') || Character.digit(text.charAt(markerIndex + 1), 16) < 0) {
				return false;
			}
		}
		return true;
	}

	private static int findTagEnd(String text, int start) {
		char quote = 0;
		for (int index = start + 1; index < text.length(); index++) {
			char current = text.charAt(index);
			if (current == '\\') {
				index++;
			} else if (quote != 0) {
				if (current == quote) {
					quote = 0;
				}
			} else if (current == '\'' || current == '"') {
				quote = current;
			} else if (current == '>') {
				return index;
			} else if (current == '<') {
				return -1;
			}
		}
		return -1;
	}
}
