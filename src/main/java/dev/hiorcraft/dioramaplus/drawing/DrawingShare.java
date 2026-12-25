package dev.hiorcraft.dioramaplus.drawing;

import dev.diorama.drawing.Drawing;
import dev.diorama.drawing.DrawingStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;

/**
 * Die eigenen Zeichnungen der Dimension, in der der Spieler ist, als {@link DrawingPack} heraus
 * und die eines anderen hinein. Dateien liegen in {@code .minecraft/diorama-drawings/}. Über
 * Dioramas {@link DrawingStore}, der jede Änderung selbst speichert. Nur Client-Thread.
 */
public final class DrawingShare {
	private static final long MAX_FILE = 32 << 20;

	private DrawingShare() {
	}

	/** Was ein Import getan hat. {@code from} ist die Dimension, aus der die Zeichnungen stammen. */
	public record Imported(int added, int alreadyThere, String from) {
	}

	public static Path folder() {
		return Minecraft.getInstance().gameDirectory.toPath().resolve("diorama-drawings");
	}

	private static String dimension(Minecraft mc) {
		return mc.level == null ? null : mc.level.dimension().identifier().toString();
	}

	/** Die Zeichnungen der Dimension, in der der Spieler ist, oder null, solange Diorama die Welt nicht kennt. */
	public static DrawingPack collect(Minecraft mc) {
		String dimension = dimension(mc);
		DrawingStore store = dimension == null ? null : DrawingStore.get();
		if (store == null) {
			return null;
		}
		List<DrawingPack.Item> items = new ArrayList<>();
		for (Drawing drawing : store.in(dimension)) {
			items.add(item(drawing));
		}
		return new DrawingPack(dimension, items);
	}

	private static DrawingPack.Item item(Drawing drawing) {
		double[] points = new double[drawing.points.length];
		for (int i = 0; i < points.length; i++) {
			points[i] = DrawingPack.rounded(drawing.points[i]);
		}
		return new DrawingPack.Item(drawing.kind.name(), drawing.color, drawing.turns, points, drawing.text == null ? "" : drawing.text);
	}

	/** Schreibt die Zeichnungen in eine Datei mit diesem Namen und gibt sie zurück. */
	public static Path write(DrawingPack pack, String name) throws IOException {
		Path folder = folder();
		Files.createDirectories(folder);
		Path file = folder.resolve(fileName(name));
		Files.writeString(file, pack.toJson(), StandardCharsets.UTF_8);
		return file;
	}

	/** Ein Dateiname aus dem, was der Spieler eingab: nur Unverfängliches, immer {@code .json}, immer im Ordner. */
	static String fileName(String name) {
		String base = name.strip();
		if (base.toLowerCase(java.util.Locale.ROOT).endsWith(".json")) {
			base = base.substring(0, base.length() - 5);
		}
		base = base.replaceAll("[^A-Za-z0-9 _.\\-äöüÄÖÜß]+", "_").replaceAll("^[. ]+", "");
		return (base.isEmpty() ? "zeichnungen" : base) + ".json";
	}

	/** Die Dateien im Ordner, ohne Endung. */
	public static List<String> files() {
		List<String> names = new ArrayList<>();
		Path folder = folder();
		if (Files.isDirectory(folder)) {
			try (Stream<Path> list = Files.list(folder)) {
				list.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".json")).sorted()
					.forEach(name -> names.add(name.substring(0, name.length() - 5)));
			} catch (IOException | RuntimeException e) {
				// Dann gibt es keine Vorschläge.
			}
		}
		return names;
	}

	public static DrawingPack readFile(String name) throws IOException {
		Path file = folder().resolve(fileName(name));
		if (!Files.isRegularFile(file)) {
			throw new IOException("Die Datei " + file.getFileName() + " gibt es nicht");
		}
		if (Files.size(file) > MAX_FILE) {
			throw new IOException("Die Datei ist zu groß für Zeichnungen");
		}
		return DrawingPack.parse(Files.readString(file, StandardCharsets.UTF_8));
	}

	/**
	 * Legt die Zeichnungen auf die Karte der Dimension, in der der Spieler ist, über das, was dort
	 * schon gezeichnet ist. Was es genau so schon gibt, kommt nicht doppelt. Null, solange Diorama
	 * die Welt nicht kennt.
	 */
	public static Imported add(Minecraft mc, DrawingPack pack) {
		String dimension = dimension(mc);
		DrawingStore store = dimension == null ? null : DrawingStore.get();
		if (store == null) {
			return null;
		}
		List<DrawingPack.Item> existing = new ArrayList<>();
		for (Drawing drawing : store.in(dimension)) {
			existing.add(item(drawing));
		}
		List<Drawing> fresh = new ArrayList<>();
		int already = 0;
		for (DrawingPack.Item item : pack.drawings) {
			if (existing.stream().anyMatch(item::same)) {
				already++;
				continue;
			}
			existing.add(item);
			Drawing drawing = new Drawing();
			drawing.kind = Drawing.Kind.valueOf(item.kind);
			drawing.dimension = dimension;
			drawing.color = item.color;
			drawing.turns = Math.floorMod(item.turns, 4);
			drawing.points = item.points.clone();
			drawing.text = item.text;
			if (drawing.complete()) {
				fresh.add(drawing);
			}
		}
		if (!fresh.isEmpty()) {
			store.batch(() -> fresh.forEach(store::add));
		}
		return new Imported(fresh.size(), already, pack.dimension);
	}
}
