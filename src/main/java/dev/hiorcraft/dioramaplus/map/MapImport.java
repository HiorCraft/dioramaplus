package dev.hiorcraft.dioramaplus.map;

import dev.diorama.MapSession;
import dev.diorama.WorldKey;
import dev.diorama.data.ChunkSave;
import dev.diorama.render.MapLevel;
import dev.diorama.render.SavedChunkImport;
import dev.diorama.share.ShareClient;
import dev.diorama.waypoint.XaeroImport;
import dev.hiorcraft.dioramaplus.DioramaPlus;
import dev.hiorcraft.dioramaplus.PlusConfig;
import dev.hiorcraft.dioramaplus.xaero.XaeroMaps;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Zeichnet eine Karte von Xaero's World Map in Dioramas Karte der Welt, in der der Spieler ist.
 * Dazu läuft Dioramas eigenes Füllen aus dem Spielstand ({@link SavedChunkImport}) mit der
 * Xaero-Karte als Quelle. Diorama merkt sich den Fortschritt pro Chunk selbst, und Land, das der
 * Spieler mit Diorama schon gesehen hat, bleibt wie es ist.
 *
 * <p>Der Einstieg dort ist nicht Teil von Dioramas API, sondern eine private Methode. Ändert
 * Diorama sie, meldet der Import das und tut nichts. Nur Client-Thread.
 */
public final class MapImport {
	private static Method start;
	private static boolean startMissing;

	private static SavedChunkImport job;
	private static XaeroChunkSave save;
	private static MapSession session;
	private static String worldDimension;
	private static int ticks;
	private static int hintWait;

	private MapImport() {
	}

	/** Was über den laufenden Import zu sagen ist. */
	public record Status(Path folder, int chunksLeft, int percent) {
	}

	/** Diorama-Welt und Dimension, unter der ein Import gemerkt wird, oder null außerhalb einer Server-Welt. */
	private static String key(Minecraft mc) {
		ClientLevel level = mc.level;
		String world = level == null ? null : WorldKey.current(level);
		return world == null ? null : world + "|" + level.dimension().identifier();
	}

	/** Warum hier nichts importiert werden kann, als Übersetzungsschlüssel, oder null. */
	public static String unavailable(Minecraft mc) {
		if (mc.level == null) {
			return "dioramaplus.import.no_world";
		}
		if (mc.getSingleplayerServer() != null) {
			return "dioramaplus.import.singleplayer";
		}
		if (ShareClient.sharing()) {
			return "dioramaplus.import.shared";
		}
		MapSession current = MapSession.get();
		if (current == null || key(mc) == null) {
			return "dioramaplus.import.not_ready";
		}
		if (current.map().importFolder() == null) {
			return "dioramaplus.import.no_folder";
		}
		return startMissing ? "dioramaplus.import.incompatible" : null;
	}

	/** Die Xaero-Karten für die Welt und Dimension, in der der Spieler ist. */
	public static List<XaeroMaps.Found> available(Minecraft mc) {
		ServerData data = mc.getCurrentServer();
		if (mc.level == null || data == null || WorldKey.isRealm(data)) {
			return List.of();
		}
		Path config = FabricLoader.getInstance().getConfigDir();
		Path options = config.resolve("xaero").resolve("minimap").resolve("client.cfg");
		List<String> worlds = XaeroImport.serverFolders(data.ip, byAddress(options));
		Path base = mc.gameDirectory.toPath().resolve("xaero").resolve("world-map");
		return XaeroMaps.find(base, worlds, mc.level.dimension().identifier().toString());
	}

	/** Xaero's Option "nach Serveradresse unterscheiden", oder null wenn sie nirgends steht. */
	private static Boolean byAddress(Path options) {
		if (!Files.isRegularFile(options)) {
			return null;
		}
		try {
			for (String line : Files.readAllLines(options)) {
				String[] parts = line.split("=");
				if (parts.length == 2 && parts[0].trim().equals("differentiate_by_server_address")) {
					return parts[1].trim().equals("true");
				}
			}
		} catch (java.io.IOException | RuntimeException e) {
			// Dann werden beide Ordnernamen versucht.
		}
		return null;
	}

	/** Die Karte, die zur Level-ID der Welt gehört, in der der Spieler ist, oder null. */
	public static XaeroMaps.Found matching(Minecraft mc, List<XaeroMaps.Found> maps) {
		String world = mc.level == null ? null : WorldKey.current(mc.level);
		int at = world == null ? -1 : world.lastIndexOf("-id-");
		if (at < 0) {
			return null;
		}
		try {
			String id = "mw$" + Integer.parseUnsignedInt(world.substring(at + 4), 16);
			for (XaeroMaps.Found map : maps) {
				if (map.id().equals(id)) {
					return map;
				}
			}
		} catch (NumberFormatException e) {
			// Kein Ordner mit Level-ID.
		}
		return null;
	}

	/** Startet den Import dieser Karte und merkt ihn sich, bis er fertig ist. Gibt zurück, ob er läuft. */
	public static boolean begin(Minecraft mc, Path folder) {
		String key = key(mc);
		if (key == null || unavailable(mc) != null) {
			return false;
		}
		stop();
		PlusConfig config = PlusConfig.get();
		config.imports.put(key, folder.toString());
		config.save();
		return launch(mc, key, folder);
	}

	/** Bricht den Import für diese Welt ab; was schon gezeichnet ist, bleibt. */
	public static boolean cancel(Minecraft mc) {
		String key = key(mc);
		boolean had = job != null;
		stop();
		if (key != null && PlusConfig.get().imports.remove(key) != null) {
			PlusConfig.get().save();
			had = true;
		}
		return had;
	}

	public static Status status() {
		return job == null || save == null ? null : new Status(save.folder(), job.chunksLeft(), job.percentDone());
	}

	private static boolean launch(Minecraft mc, String key, Path folder) {
		MapSession current = MapSession.get();
		ClientLevel level = mc.level;
		if (current == null || level == null || !Files.isDirectory(folder)) {
			return false;
		}
		MapLevel map = current.map();
		XaeroChunkSave source = new XaeroChunkSave(level, folder, () -> Minecraft.getInstance().level == level && MapSession.get() == current);
		try {
			Consumer<List<?>> portals = spots -> {
			};
			job = (SavedChunkImport) startMethod().invoke(null, map, source, portals);
		} catch (ReflectiveOperationException | RuntimeException e) {
			startMissing = true;
			DioramaPlus.LOGGER.error("Dioramas Karten-Füllen lässt sich in dieser Diorama-Version nicht starten; der Xaero-Import ist aus", e);
			return false;
		}
		save = source;
		session = current;
		worldDimension = key;
		DioramaPlus.LOGGER.info("Importiere die Xaero-Karte {} in {}", folder, key);
		return true;
	}

	private static Method startMethod() throws NoSuchMethodException {
		if (start == null) {
			Method method = SavedChunkImport.class.getDeclaredMethod("start", MapLevel.class, ChunkSave.class, Consumer.class);
			method.setAccessible(true);
			start = method;
		}
		return start;
	}

	private static void stop() {
		if (job != null) {
			job.stop();
		}
		job = null;
		save = null;
		session = null;
		worldDimension = null;
	}

	/** Jeden Client-Tick. */
	public static void tick(Minecraft mc) {
		if (job != null && (mc.level == null || MapSession.get() != session)) {
			stop();
		}
		if (++ticks % 20 != 0 || mc.level == null || mc.player == null) {
			return;
		}
		String key = key(mc);
		if (key == null) {
			return;
		}
		PlusConfig config = PlusConfig.get();
		if (job != null) {
			if (key.equals(worldDimension) && job.idle() && job.chunksLeft() == 0) {
				stop();
				config.imports.remove(key);
				config.save();
				mc.player.sendSystemMessage(Component.translatable("dioramaplus.import.done").withStyle(ChatFormatting.GREEN));
			} else if (ticks % 100 == 0) {
				// Solange der Import läuft, ist die Karte lückenhaft und der Nebel öffnet sich nur
				// stückweise: der Fortschritt über der Schnellleiste sagt, dass das noch nicht alles ist.
				Status status = status();
				if (status != null && key.equals(worldDimension)) {
					mc.player.sendOverlayMessage(Component.translatable("dioramaplus.import.progress", status.percent(), status.chunksLeft()));
				}
			}
			return;
		}
		if (unavailable(mc) != null) {
			return;
		}
		String remembered = config.imports.get(key);
		if (remembered != null) {
			// Ein Import von vorhin, den ein Weltwechsel oder das Beenden des Spiels unterbrochen hat.
			if (!launch(mc, key, Path.of(remembered)) && !startMissing && !Files.isDirectory(Path.of(remembered))) {
				config.imports.remove(key);
				config.save();
			}
			return;
		}
		if (config.importHint && !config.hinted.contains(key) && ++hintWait >= 5) {
			hintWait = 0;
			config.hinted.add(key);
			config.save();
			List<XaeroMaps.Found> maps = available(mc);
			if (!maps.isEmpty()) {
				MutableComponent show = Component.translatable("dioramaplus.import.hint.show")
					.withStyle(style -> style.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand("/dioramaplus import")));
				mc.player.sendSystemMessage(Component.translatable("dioramaplus.import.hint", maps.size()).append(" ").append(show));
			}
		}
	}

	/** Die Verbindung ist weg. */
	public static void onDisconnect() {
		stop();
		hintWait = 0;
	}
}
