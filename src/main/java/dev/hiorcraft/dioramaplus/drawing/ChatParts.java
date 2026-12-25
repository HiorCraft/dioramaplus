package dev.hiorcraft.dioramaplus.drawing;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Geteilte Zeichnungen als Chatnachrichten: {@code DPS:<Kennung>:<Teil>/<Teile>:<Inhalt>}, der
 * Inhalt aus {@link DrawingPack#toChatPayload} auf so viele Nachrichten verteilt wie nötig. Ohne
 * Minecraft-Typen, damit es sich ohne Spiel testen lässt.
 */
public final class ChatParts {
	/** Mehr Nachrichten hintereinander schickt das Addon nicht: Server werten das als Spam. */
	public static final int MAX_PARTS = 3;
	/** Zeichen Inhalt pro Nachricht. Mit Befehl, Name und Kopf bleibt das unter den 256 des Chats. */
	public static final int PART_LENGTH = 200;
	private static final Pattern PART = Pattern.compile("DPS:([0-9a-z]{4}):([1-9])/([1-9]):([A-Za-z0-9_-]{1,230})");
	private static final long EXPIRES_MS = 60_000;
	private static final int MAX_WAITING = 8;

	private ChatParts() {
	}

	public record Part(String id, int index, int count, String content) {
	}

	/** Wie viele Nachrichten der Inhalt braucht. */
	public static int partsFor(String payload) {
		return Math.max(1, (payload.length() + PART_LENGTH - 1) / PART_LENGTH);
	}

	/** Die Nachrichten für den Inhalt, in der Reihenfolge, in der sie gesendet werden. */
	public static List<String> split(String payload, String id) {
		int count = partsFor(payload);
		List<String> out = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			String content = payload.substring(i * PART_LENGTH, Math.min(payload.length(), (i + 1) * PART_LENGTH));
			out.add("DPS:" + id + ":" + (i + 1) + "/" + count + ":" + content);
		}
		return out;
	}

	/** Der Teil in einer Chatzeile, was auch immer der Server davor und dahinter schreibt, oder null. */
	public static Part find(String line) {
		Matcher matcher = PART.matcher(line);
		if (!matcher.find()) {
			return null;
		}
		int index = Integer.parseInt(matcher.group(2));
		int count = Integer.parseInt(matcher.group(3));
		return index > count || count > MAX_PARTS ? null : new Part(matcher.group(1), index, count, matcher.group(4));
	}

	/** Sammelt Teile, bis eine Sendung vollständig ist. Was nach einer Minute nicht fertig ist, verfällt. */
	public static final class Assembler {
		private record Waiting(String[] parts, long since) {
		}

		private final Map<String, Waiting> waiting = new LinkedHashMap<>();

		/** Der ganze Inhalt, wenn dieser Teil der letzte fehlende war, sonst null. */
		public String add(Part part, long now) {
			this.waiting.values().removeIf(entry -> now - entry.since() > EXPIRES_MS);
			Waiting entry = this.waiting.get(part.id());
			if (entry == null || entry.parts().length != part.count()) {
				entry = new Waiting(new String[part.count()], now);
				this.waiting.put(part.id(), entry);
				Iterator<String> oldest = this.waiting.keySet().iterator();
				while (this.waiting.size() > MAX_WAITING && oldest.hasNext()) {
					oldest.next();
					oldest.remove();
				}
			}
			entry.parts()[part.index() - 1] = part.content();
			StringBuilder all = new StringBuilder();
			for (String content : entry.parts()) {
				if (content == null) {
					return null;
				}
				all.append(content);
			}
			this.waiting.remove(part.id());
			return all.toString();
		}

		public void clear() {
			this.waiting.clear();
		}
	}
}
