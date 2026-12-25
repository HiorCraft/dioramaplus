package dev.hiorcraft.dioramaplus;

/** Welches der 16 Vanilla-Banner auf Karten der Farbe eines Wegpunkts am nächsten kommt. Rein, ohne Minecraft. */
public final class BannerColours {
	private static final String[] NAMES = {
		"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
		"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
	};
	/** Die Farben der Farbstoffe, in der Reihenfolge von {@link #NAMES}. */
	private static final int[] RGB = {
		0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
		0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21
	};

	private BannerColours() {
	}

	/** Der Name des Farbstoffs, etwa {@code light_blue}; Alpha in {@code colour} zählt nicht. */
	public static String nearest(int colour) {
		int r = colour >> 16 & 0xFF;
		int g = colour >> 8 & 0xFF;
		int b = colour & 0xFF;
		int best = 0;
		long bestDistance = Long.MAX_VALUE;
		for (int i = 0; i < RGB.length; i++) {
			long dr = r - (RGB[i] >> 16 & 0xFF);
			long dg = g - (RGB[i] >> 8 & 0xFF);
			long db = b - (RGB[i] & 0xFF);
			long distance = dr * dr + dg * dg + db * db;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = i;
			}
		}
		return NAMES[best];
	}

	/** Der Pfad der Textur im Namensraum {@code minecraft}. */
	public static String texture(int colour) {
		return "textures/map/decorations/" + nearest(colour) + "_banner.png";
	}
}
