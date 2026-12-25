package dev.hiorcraft.dioramaplus;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Regen auf Dioramas Karte, solange es in der Welt regnet: ein leichter dunkler Schleier und
 * fallende Tropfen über dem ganzen Bild. Nur Anzeige; die Karte selbst bleibt, wie sie ist.
 */
final class MapRain {
	private static final String MAP_SCREEN = "dev.diorama.MapScreen";
	/** Tropfen bei vollem Regen auf einer Fläche von 1000 x 1000 GUI-Pixeln. */
	private static final int DROPS = 260;
	private static final int MAX_DROPS = 900;

	private MapRain() {
	}

	static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (screen.getClass().getName().equals(MAP_SCREEN)) {
				ScreenEvents.afterExtract(screen).register(MapRain::draw);
			}
		});
	}

	private static void draw(Screen screen, GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		if (!PlusConfig.get().mapRain || mc.level == null) {
			return;
		}
		float rain = mc.level.getRainLevel(1);
		if (rain <= 0.01F) {
			return;
		}
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		graphics.fill(0, 0, width, height, Math.round(34 * rain) << 24 | 0x1A2740);
		int drops = Math.min(MAX_DROPS, Math.round(DROPS * rain * width * height / 1_000_000F));
		long now = System.nanoTime() / 1_000_000L;
		int colour = Math.round(120 * rain) << 24 | 0xB4CCFF;
		for (int i = 0; i < drops; i++) {
			// Jeder Tropfen hat seine feste Spalte, Länge und Geschwindigkeit; nur die Höhe läuft mit der Zeit.
			int seed = i * 0x9E3779B1;
			int x = Math.floorMod(seed >>> 7, width);
			int length = 5 + Math.floorMod(seed >>> 3, 6);
			float speed = 0.35F + Math.floorMod(seed >>> 17, 100) / 400F;
			int span = height + length;
			int y = (int) Math.floorMod((long) (now * speed) + Math.floorMod(seed >>> 11, span), (long) span) - length;
			graphics.fill(x, y, x + 1, y + length, colour);
		}
	}
}
