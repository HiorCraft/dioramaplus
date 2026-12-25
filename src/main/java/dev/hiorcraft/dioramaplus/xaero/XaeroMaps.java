package dev.hiorcraft.dioramaplus.xaero;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Die Karten, die Xaero's World Map für eine Welt und Dimension gespeichert hat:
 * {@code xaero/world-map/<Welt>/<Dimension>/<Karte>/<x>_<z>.zip}. Auf einem Server heißt der
 * Weltordner {@code Multiplayer_<Adresse>}, die Karte {@code mw$<Level-ID>}, wenn der Server
 * seine Welten benennt, sonst {@code mw$default} oder ein eigener Name. Nur gelesen. Ohne
 * Minecraft-Typen, damit es sich ohne Spiel testen lässt.
 */
public final class XaeroMaps {
	private XaeroMaps() {
	}

	/**
	 * Eine Karte.
	 *
	 * @param id der Ordnername, etwa {@code mw$596748157}
	 * @param name wie die Karte in Xaero's heißt, oder leer
	 * @param regions wie viele Regionsdateien sie hat
	 */
	public record Found(Path folder, String id, String name, int regions, long bytes, long lastModified) {
	}

	/**
	 * Die Ordnernamen, unter denen Xaero's eine Dimension ablegt, wahrscheinlichster zuerst.
	 * {@code dimension} wie {@code minecraft:overworld}.
	 */
	public static List<String> dimensionFolders(String dimension) {
		List<String> names = new ArrayList<>();
		switch (dimension) {
			case "minecraft:overworld" -> names.add("null");
			case "minecraft:the_nether" -> names.add("DIM-1");
			case "minecraft:the_end" -> names.add("DIM1");
			default -> {
			}
		}
		names.add(dimension.replace(':', '$').replace('/', '%'));
		return names;
	}

	/**
	 * Die Karten der Dimension im ersten Weltordner aus {@code worlds}, den es unter {@code base}
	 * gibt und der dort welche hat. Die größte zuerst.
	 */
	public static List<Found> find(Path base, List<String> worlds, String dimension) {
		for (String world : worlds) {
			Path worldFolder = base.resolve(world);
			if (!Files.isDirectory(worldFolder)) {
				continue;
			}
			for (String name : dimensionFolders(dimension)) {
				Path folder = worldFolder.resolve(name);
				if (Files.isDirectory(folder)) {
					List<Found> found = maps(folder);
					if (!found.isEmpty()) {
						return found;
					}
				}
			}
		}
		return List.of();
	}

	private static List<Found> maps(Path dimensionFolder) {
		Map<String, String> names = names(dimensionFolder.resolve("dimension_config.txt"));
		List<Found> found = new ArrayList<>();
		try (Stream<Path> folders = Files.list(dimensionFolder)) {
			for (Path folder : (Iterable<Path>) folders::iterator) {
				if (!Files.isDirectory(folder)) {
					continue;
				}
				int regions = 0;
				long bytes = 0;
				long modified = 0;
				for (Path file : regionFiles(folder)) {
					regions++;
					bytes += Files.size(file);
					modified = Math.max(modified, Files.getLastModifiedTime(file).toMillis());
				}
				if (regions > 0) {
					String id = folder.getFileName().toString();
					found.add(new Found(folder, id, names.getOrDefault(id, ""), regions, bytes, modified));
				}
			}
		} catch (IOException | RuntimeException e) {
			return List.of();
		}
		found.sort(Comparator.comparingInt(Found::regions).reversed().thenComparing(Found::id));
		return found;
	}

	/** Die Regionsdateien direkt in einem Kartenordner. Höhlenebenen liegen in Unterordnern und zählen nicht. */
	public static List<Path> regionFiles(Path mapFolder) throws IOException {
		List<Path> files = new ArrayList<>();
		try (Stream<Path> list = Files.list(mapFolder)) {
			for (Path file : (Iterable<Path>) list::iterator) {
				if (XaeroRegion.coordinates(file.getFileName().toString()) != null && Files.isRegularFile(file)) {
					files.add(file);
				}
			}
		}
		return files;
	}

	/** Die Namen der Karten aus den Zeilen {@code MWName:<Ordner>:<Name>}. */
	private static Map<String, String> names(Path config) {
		Map<String, String> names = new HashMap<>();
		if (!Files.isRegularFile(config)) {
			return names;
		}
		try {
			for (String line : Files.readAllLines(config, StandardCharsets.UTF_8)) {
				String[] parts = line.split(":", 3);
				if (parts.length == 3 && parts[0].equals("MWName")) {
					names.put(parts[1], parts[2].replace("^col^", ":"));
				}
			}
		} catch (IOException | RuntimeException e) {
			// Ohne Namen bleiben die Ordnernamen.
		}
		return names;
	}
}
