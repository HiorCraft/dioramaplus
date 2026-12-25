package dev.hiorcraft.dioramaplus;

import dev.diorama.XaeroChannels;
import java.lang.reflect.Field;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/**
 * Getrackte Spieler (Freunde, Clan-Mitglieder) auf Dioramas Karte, auch wenn Xaero's Mods
 * installiert sind. Server melden sie über Xaero's Kanäle. Ohne Xaero's liest Diorama sie selbst;
 * mit Xaero's überlässt es ihm die Kanäle und liest nur Level-IDs mit, die Spieler erscheinen
 * dann nur auf Xaero's Karte. Hier wird Diorama gesagt, auf diesen Kanälen alles mitzulesen.
 * Xaero's bekommt weiter jede Nachricht und antwortet dem Server wie bisher.
 *
 * <p>Das greift in private Felder von Diorama ein. Gibt es sie nicht mehr, bleibt es aus.
 */
final class TrackerBridge {
	private static final List<String> MINIMAP_MODS = List.of("xaerominimap", "xaerominimapfair", "xaerobetterpvp");

	private static Field trackerChannel;
	private static Object channel;
	private static boolean active;

	private TrackerBridge() {
	}

	/** Einmal, nachdem Diorama seine Kanäle angemeldet hat. */
	@SuppressWarnings("unchecked")
	static void start() {
		boolean minimap = MINIMAP_MODS.stream().anyMatch(FabricLoader.getInstance()::isModLoaded);
		boolean worldMap = FabricLoader.getInstance().isModLoaded("xaeroworldmap");
		if (!minimap && !worldMap || !PlusConfig.get().trackedPlayersWithXaero) {
			return;
		}
		if (!worldMap) {
			// Ohne Xaero's World Map würde Diorama dem Server ein zweites Mal antworten, auf einem
			// Kanal, den es nicht angemeldet hat.
			DioramaPlus.LOGGER.info("Nur Xaero's Minimap ist installiert; getrackte Spieler bleiben bei ihr");
			return;
		}
		try {
			Field claimed = XaeroChannels.class.getDeclaredField("CLAIMED");
			Field taken = XaeroChannels.class.getDeclaredField("TAKEN");
			trackerChannel = XaeroChannels.class.getDeclaredField("trackerChannel");
			claimed.setAccessible(true);
			taken.setAccessible(true);
			trackerChannel.setAccessible(true);
			List<Identifier> takenChannels = (List<Identifier>) taken.get(null);
			for (Identifier id : (List<Identifier>) claimed.get(null)) {
				if (!takenChannels.contains(id)) {
					takenChannels.add(id);
				}
			}
			// Server senden auf dem Kanal der Minimap, wenn der Client sie hat, sonst auf dem der Weltkarte.
			channel = minimap ? XaeroChannels.MINIMAP : XaeroChannels.WORLD_MAP;
			active = true;
			DioramaPlus.LOGGER.info("Getrackte Spieler von {} gehen auch an Diorama", minimap ? "xaerominimap:main" : "xaeroworldmap:main");
		} catch (ReflectiveOperationException | RuntimeException e) {
			DioramaPlus.LOGGER.warn("Diese Diorama-Version liest Xaero's Kanäle anders; getrackte Spieler bleiben bei Xaero's", e);
		}
	}

	/** Jeden Client-Tick: Diorama vergisst den Kanal bei jedem Serverwechsel. */
	static void tick() {
		if (!active) {
			return;
		}
		try {
			if (trackerChannel.get(null) == null) {
				trackerChannel.set(null, channel);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			active = false;
			DioramaPlus.LOGGER.warn("Getrackte Spieler lassen sich nicht mehr an Diorama geben", e);
		}
	}
}
