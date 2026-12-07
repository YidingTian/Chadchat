package basementhost.randomchad.util;

import basementhost.randomchad.model.CrossServerChatMessage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.ArrayList;

public final class CrossServerChatComponents {
	private static final GsonComponentSerializer JSON = GsonComponentSerializer.gson();
	private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

	private CrossServerChatComponents() {}

	public static String encode(Component input, String plain) {
		try {
			String json = JSON.serialize(visualCopy(input, 0, new int[]{1024}));
			if (json.length() <= CrossServerChatMessage.MAX_COMPONENT_LENGTH) {
				return json;
			}
		} catch (IllegalArgumentException ignored) {
			// Fall back to literal text when a component cannot be sent safely.
		}
		return JSON.serialize(Component.text(plain));
	}

	public static Component decode(String input, String fallback, boolean checkPlainText) {
		try {
			Component visual = visualCopy(JSON.deserialize(input), 0, new int[]{1024});
			if (!checkPlainText || PLAIN.serialize(visual).equals(fallback)) {
				return visual;
			}
		} catch (RuntimeException | StackOverflowError ignored) {
			// A damaged or unsupported stored component must never interrupt delivery.
		}
		return Component.text(fallback);
	}

	private static Component visualCopy(Component component, int depth, int[] remaining) {
		if (!(component instanceof TextComponent text) || depth > 32 || --remaining[0] < 0) {
			throw new IllegalArgumentException("Unsupported cross-server chat component");
		}

		var children = new ArrayList<Component>(text.children().size());
		for (Component child : text.children()) {
			children.add(visualCopy(child, depth + 1, remaining));
		}

		// Carry only visual colors and decorations between servers.
		Style style = Style.style().color(text.color()).decorations(text.decorations()).build();
		return Component.text(text.content()).style(style).children(children);
	}
}
