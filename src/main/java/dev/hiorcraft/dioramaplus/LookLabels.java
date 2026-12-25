package dev.hiorcraft.dioramaplus;

import java.util.Locale;

/**
 * Wegpunkt-Labels in der Welt nur beim Anschauen: Diorama selbst kennt nur „immer“, „nur
 * Entfernung“, „automatisch“ und „nie“. Rein, ohne Minecraft, damit es sich testen lässt.
 */
public final class LookLabels {
	/** Was unter einem Wegpunkt steht, auf den das Fadenkreuz zeigt; sonst steht dort nichts. */
	public enum Mode {
		/** Dioramas eigene Einstellung gilt. */
		OFF,
		NAME,
		NAME_DISTANCE,
		DISTANCE;

		public static Mode parse(String text) {
			try {
				return valueOf(text.toUpperCase(Locale.ROOT));
			} catch (IllegalArgumentException e) {
				return null;
			}
		}

		public String id() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	/** Wie Diorama Name und Entfernung trennt. */
	private static final String SEPARATOR = " · ";

	private LookLabels() {
	}

	/**
	 * Das Label aus Dioramas vollem Text „Name · 123 m“. Leer heißt: keins zeigen.
	 * {@code looking}: das Fadenkreuz ist nah am Wegpunkt.
	 */
	public static String label(Mode mode, String full, boolean looking) {
		if (mode == Mode.OFF) {
			return full;
		}
		if (!looking) {
			return "";
		}
		// Die Entfernung steht hinten; ein Name darf den Trenner selbst enthalten.
		int split = full.lastIndexOf(SEPARATOR);
		if (split < 0) {
			return mode == Mode.NAME ? "" : full;
		}
		return switch (mode) {
			case NAME -> full.substring(0, split);
			case DISTANCE -> full.substring(split + SEPARATOR.length());
			default -> full;
		};
	}
}
