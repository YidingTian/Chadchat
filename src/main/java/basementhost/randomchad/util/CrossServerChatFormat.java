package basementhost.randomchad.util;

import basementhost.randomchad.model.CrossServerChatMessage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.ParsingException;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

import java.util.HashSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CrossServerChatFormat {
	public static final String DEFAULT_FORMAT = "<dark_gray>[{server}]</dark_gray> {translate_button} {player_name}<white>: </white>{message}";
	private static final String CHAT_COLOR_START = "%ctag_chatcolor_start%";
	private static final String CHAT_COLOR_END = "%ctag_chatcolor_end%";
	private static final String SERVER = "{server}";
	private static final String PREFIX = "{player_prefix}";
	private static final String SUFFIX = "{player_suffix}";
	private static final Pattern PLACEHOLDER = Pattern.compile("%[A-Za-z0-9.-]+_[^%<>\r\n]+%");
	private static final Pattern SOLID = Pattern.compile("<color:#[0-9a-f]{6}>", Pattern.CASE_INSENSITIVE);
	private static final Pattern GRADIENT = Pattern.compile("<gradient:#[0-9a-f]{6}(?::#[0-9a-f]{6}){1,31}>",
			Pattern.CASE_INSENSITIVE);
	private static final int MAX_PLACEHOLDERS = 64;
	private static final int MAX_VALUE_LENGTH = 4096;

	private CrossServerChatFormat() {}

	public static String capture(String format, Function<String, String> resolve, String prefix, String suffix,
								 String serverDisplayName) {
		JsonObject values = new JsonObject();
		if (serverDisplayName != null && !serverDisplayName.isBlank()
				&& serverDisplayName.length() <= MAX_VALUE_LENGTH) {
			values.addProperty(SERVER, serverDisplayName.strip());
		}
		add(values, PREFIX, prefix);
		add(values, SUFFIX, suffix);
		var seen = new HashSet<String>();
		Matcher tokens = PLACEHOLDER.matcher(effectiveFormat(format));
		while (seen.size() < MAX_PLACEHOLDERS && tokens.find()) {
			String token = tokens.group();
			if (seen.add(token)) {
				add(values, token, resolve.apply(token));
			}
		}
		return values.size() == 0 ? null : values.toString();
	}

	public static Component render(String format, String origin, String context,
								   Component name, Component body, Component button) {
		String template = effectiveFormat(format);
		JsonObject values = read(context);
		String displayName = value(values, SERVER);
		String serverLabel = displayName.isBlank() ? origin : displayName;
		String start = value(values, CHAT_COLOR_START);
		String end = value(values, CHAT_COLOR_END);
		boolean wrap = template.contains(CHAT_COLOR_START) && template.contains(CHAT_COLOR_END)
				&& ((SOLID.matcher(start).matches() && end.equalsIgnoreCase("</color>"))
						|| (GRADIENT.matcher(start).matches() && end.equalsIgnoreCase("</gradient>")));
		var resolvers = TagResolver.builder()
				.resolver(Placeholder.component("server", Component.text(serverLabel)))
				.resolver(Placeholder.component("translate_button", button))
				.resolver(Placeholder.component("player_name", name))
				.resolver(Placeholder.component("player_prefix", ChatTextUtil.parseColors(value(values, PREFIX))))
				.resolver(Placeholder.component("player_suffix", ChatTextUtil.parseColors(value(values, SUFFIX))))
				.resolver(Placeholder.component("message", body));

		Matcher tokens = PLACEHOLDER.matcher(template
				.replace(SERVER, "<server>")
				.replace("{translate_button}", "<translate_button>")
				.replace("{player_name}", "<player_name>")
				.replace(PREFIX, "<player_prefix>")
				.replace(SUFFIX, "<player_suffix>")
				.replace("{message}", "<message>"));
		StringBuilder resolved = new StringBuilder();
		int index = 0;
		while (tokens.find()) {
			String token = tokens.group();
			String replacement;
			switch (token) {
				case CHAT_COLOR_START -> replacement = wrap ? start : "";
				case CHAT_COLOR_END -> replacement = wrap ? end : "";
				default -> {
					String key = "chadchat_papi_" + index++;
					String text = value(values, token);
					Component component = text.isEmpty() && token.equalsIgnoreCase("%ctag_coloredname_minimessage%")
							? name : ChatTextUtil.parseColors(text);
					resolvers.resolver(Placeholder.component(key, component));
					replacement = "<" + key + ">";
				}
			}
			tokens.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
		}
		tokens.appendTail(resolved);

		try {
			return ChatTextUtil.parseFormat(resolved.toString(), resolvers.build());
		} catch (ParsingException e) {
			return Component.text("[" + serverLabel + "] ", NamedTextColor.DARK_GRAY)
					.append(button).appendSpace().append(name).append(Component.text(": ")).append(body);
		}
	}

	private static String effectiveFormat(String format) {
		return format == null || !format.contains("{message}") ? DEFAULT_FORMAT : format;
	}

	private static void add(JsonObject values, String token, String resolved) {
		if (resolved == null || resolved.isEmpty() || resolved.length() > MAX_VALUE_LENGTH
				|| PLACEHOLDER.matcher(resolved).matches()) {
			return;
		}
		values.addProperty(token, resolved);
		if (values.toString().length() > CrossServerChatMessage.MAX_FORMAT_CONTEXT_LENGTH) {
			values.remove(token);
		}
	}

	private static JsonObject read(String context) {
		if (context != null && context.length() <= CrossServerChatMessage.MAX_FORMAT_CONTEXT_LENGTH) {
			try {
				var json = JsonParser.parseString(context);
				if (json.isJsonObject()) {
					return json.getAsJsonObject();
				}
			} catch (JsonParseException ignored) {
				// Older servers and unusable snapshots fall back to the sender's display name.
			}
		}
		return new JsonObject();
	}

	private static String value(JsonObject values, String key) {
		var field = values.get(key);
		if (field != null && field.isJsonPrimitive() && field.getAsJsonPrimitive().isString()) {
			String text = field.getAsString();
			if (text.length() <= MAX_VALUE_LENGTH) {
				return text;
			}
		}
		return "";
	}
}
