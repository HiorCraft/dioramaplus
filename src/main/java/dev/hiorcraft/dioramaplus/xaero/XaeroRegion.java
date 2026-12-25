package dev.hiorcraft.dioramaplus.xaero;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Eine Regionsdatei von Xaero's World Map ({@code <x>_<z>.zip} mit {@code region.xaero}), nur gelesen.
 *
 * <p>Eine Region deckt wie eine Minecraft-Region 32 × 32 Chunks ab: 8 × 8 "Tile-Chunks" zu je
 * 4 × 4 Chunks, jeder Chunk 16 × 16 Spalten. Pro Spalte stehen der oberste sichtbare Block, seine
 * Höhe, die durchsichtigen Blöcke darüber (Wasser, Glas, ...) und das Biom drin. Das Format ist
 * ein eigener Nachbau anhand echter Dateien (Speicherversionen bis 8.8); diese Klasse kennt keine
 * Minecraft-Typen und lässt sich deshalb ohne Spiel testen.
 */
public final class XaeroRegion {
	/** Was Xaero's schreibt, wenn die Spalte den Standardblock hat. */
	private static final State GRASS = new State("minecraft:grass_block", Map.of());
	private static final State WATER = new State("minecraft:water", Map.of());
	public static final State AIR = new State("minecraft:air", Map.of());

	/** Ein Blockzustand, wie er in der Datei steht. */
	public record State(String name, Map<String, String> properties) {
	}

	/**
	 * Ein Chunk. Alle Felder sind nach {@code (z << 4) | x} indiziert.
	 *
	 * @param state Index in {@link XaeroRegion#states()}
	 * @param height y des obersten Blocks, der kein Überzug ist
	 * @param top y des obersten Blocks überhaupt, mindestens {@code height}
	 * @param overlays pro Spalte die Überzüge von oben nach unten als Indizes in {@link XaeroRegion#states()}, oder null
	 * @param biome Index in {@link XaeroRegion#biomes()}, oder -1
	 */
	public record Chunk(int[] state, short[] height, short[] top, int[][] overlays, short[] biome) {
	}

	private final int regionX;
	private final int regionZ;
	private final List<State> states = new ArrayList<>();
	private final List<String> biomes = new ArrayList<>();
	/** Nach {@code (z << 5) | x} innerhalb der Region, null wo die Datei keinen Chunk hat. */
	private final Chunk[] chunks = new Chunk[1024];
	private int chunkCount;

	private XaeroRegion(int regionX, int regionZ) {
		this.regionX = regionX;
		this.regionZ = regionZ;
	}

	public int regionX() {
		return this.regionX;
	}

	public int regionZ() {
		return this.regionZ;
	}

	public List<State> states() {
		return this.states;
	}

	public List<String> biomes() {
		return this.biomes;
	}

	public int chunkCount() {
		return this.chunkCount;
	}

	/** Der Chunk an diesen Chunk-Koordinaten der Welt, oder null. */
	public Chunk chunk(int chunkX, int chunkZ) {
		if (chunkX >> 5 != this.regionX || chunkZ >> 5 != this.regionZ) {
			return null;
		}
		return this.chunks[((chunkZ & 31) << 5) | (chunkX & 31)];
	}

	/** Die Regionskoordinaten aus einem Dateinamen wie {@code -3_12.zip}, oder null. */
	public static int[] coordinates(String fileName) {
		if (!fileName.endsWith(".zip")) {
			return null;
		}
		String[] parts = fileName.substring(0, fileName.length() - 4).split("_");
		if (parts.length != 2) {
			return null;
		}
		try {
			return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	public static XaeroRegion read(Path file) throws IOException {
		int[] at = coordinates(file.getFileName().toString());
		if (at == null) {
			throw new IOException("Kein Regionsdateiname: " + file.getFileName());
		}
		try (InputStream in = Files.newInputStream(file)) {
			return read(in, at[0], at[1]);
		}
	}

	/** Liest die Zip-Datei aus {@code raw}. */
	public static XaeroRegion read(InputStream raw, int regionX, int regionZ) throws IOException {
		XaeroRegion region = new XaeroRegion(regionX, regionZ);
		try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw, 1 << 16))) {
			ZipEntry entry = zip.getNextEntry();
			if (entry == null) {
				throw new IOException("Leere Zip-Datei");
			}
			region.readData(new DataInputStream(new BufferedInputStream(zip, 1 << 16)));
		}
		return region;
	}

	private void readData(DataInputStream in) throws IOException {
		// Dateien ohne Kopf stammen aus der Zeit vor den Speicherversionen.
		int major = 0;
		int minor = -1;
		boolean is115not114 = false;
		int first = in.read();
		if (first == 0xFF) {
			int full = in.readInt();
			minor = full & 0xFFFF;
			major = (full >>> 16) & 0xFFFF;
			if (major == 2 && minor >= 5) {
				is115not114 = in.read() == 1;
			}
			if (major > 8 || minor > 8) {
				throw new IOException("Neuere Speicherversion " + major + "." + minor + ", die dieses Addon nicht kennt");
			}
			first = -1;
		}
		boolean usesColorTypes = minor < 5 || major <= 2 && !is115not114;
		boolean[] seen = new boolean[256];
		while (true) {
			int coords = first != -1 ? first : in.read();
			first = -1;
			if (coords == -1) {
				return;
			}
			int tileX = coords >> 4;
			int tileZ = coords & 15;
			if (tileX > 7 || tileZ > 7 || seen[coords]) {
				throw new IOException("Ungültiger Tile-Chunk " + coords);
			}
			seen[coords] = true;
			for (int i = 0; i < 4; i++) {
				for (int j = 0; j < 4; j++) {
					int firstParams = in.readInt();
					if (firstParams == -1) {
						continue;
					}
					Chunk chunk = new Chunk(new int[256], new short[256], new short[256], new int[256][], new short[256]);
					// Die Datei läuft erst über x, dann über z.
					for (int x = 0; x < 16; x++) {
						for (int z = 0; z < 16; z++) {
							int params = x == 0 && z == 0 ? firstParams : in.readInt();
							this.readPixel(in, params, major, minor, usesColorTypes, chunk, (z << 4) | x);
						}
					}
					if (minor >= 4) {
						in.readUnsignedByte();
					}
					if (minor >= 6) {
						in.readInt();
						if (minor >= 7) {
							in.readUnsignedByte();
						}
					}
					int cx = tileX * 4 + i;
					int cz = tileZ * 4 + j;
					this.chunks[(cz << 5) | cx] = chunk;
					this.chunkCount++;
				}
			}
		}
	}

	private void readPixel(DataInputStream in, int params, int major, int minor, boolean usesColorTypes, Chunk chunk, int index) throws IOException {
		int state;
		if ((params & 1) != 0) {
			if (major == 0) {
				// Zahlen-IDs von vor 1.13 lassen sich nicht mehr zuordnen.
				in.readInt();
				state = this.add(new State("minecraft:stone", Map.of()));
			} else if ((params & 0x200000) != 0) {
				state = this.states.size();
				this.states.add(readState(in));
			} else {
				state = this.paletteIndex(in.readInt());
			}
		} else {
			state = this.add(GRASS);
		}

		int height;
		if ((params & 0x40) != 0) {
			height = in.readUnsignedByte();
		} else {
			int highShift = minor >= 4 ? 25 : 24;
			int bits = ((params >> 12) & 0xFF) | (((params >> highShift) & 0xF) << 8);
			height = (bits << 20) >> 20;
		}
		int top = height;
		if (minor >= 4 && (params & 0x1000000) != 0) {
			// Nur die unteren 8 Bit stehen in der Datei.
			top = height + ((in.readUnsignedByte() - height) & 0xFF);
		}

		int[] overlays = null;
		if ((params & 2) != 0) {
			int count = in.readUnsignedByte();
			overlays = new int[count];
			for (int k = 0; k < count; k++) {
				int overlay = in.readInt();
				if ((overlay & 1) != 0) {
					if (major == 0) {
						in.readInt();
						overlays[k] = this.add(WATER);
					} else if ((overlay & 0x400) != 0) {
						overlays[k] = this.states.size();
						this.states.add(readState(in));
					} else {
						overlays[k] = this.paletteIndex(in.readInt());
					}
				} else {
					overlays[k] = this.add(WATER);
				}
				if (minor < 1 && (overlay & 2) != 0) {
					in.readInt();
				}
				int colorType = usesColorTypes ? (overlay >> 8) & 3 : 0;
				if (colorType == 2 || (overlay & 4) != 0) {
					in.readInt();
				}
				if (minor < 8 && (overlay & 8) != 0) {
					in.readInt();
				}
			}
		}

		int colorType = usesColorTypes ? (params >> 2) & 3 : 0;
		if (colorType == 3) {
			in.readInt();
		}
		int biome = -1;
		if (colorType != 0 && colorType != 3 || (params & 0x100000) != 0) {
			if (major < 4) {
				int id = in.readUnsignedByte();
				if (minor >= 3 && id >= 255) {
					in.readInt();
				}
			} else if ((params & 0x400000) != 0) {
				biome = this.biomes.size();
				if ((params & 0x800000) != 0) {
					in.readInt();
					this.biomes.add("");
				} else {
					this.biomes.add(in.readUTF());
				}
			} else {
				biome = in.readInt();
				if (biome < 0 || biome >= this.biomes.size()) {
					throw new IOException("Biom " + biome + " steht nicht in der Palette");
				}
			}
		}
		if (minor == 2 && (params & 0x10) != 0) {
			in.readUnsignedByte();
		}

		chunk.state()[index] = state;
		chunk.height()[index] = (short) height;
		chunk.top()[index] = (short) Math.max(top, height);
		chunk.overlays()[index] = overlays;
		chunk.biome()[index] = (short) biome;
	}

	private int paletteIndex(int index) throws IOException {
		if (index < 0 || index >= this.states.size()) {
			throw new IOException("Blockzustand " + index + " steht nicht in der Palette");
		}
		return index;
	}

	/** Zustände, die nicht aus der Palette der Datei kommen, stehen nur einmal drin. */
	private int add(State state) {
		int at = this.implied.getOrDefault(state.name(), -1);
		if (at < 0) {
			// Hinten in einer eigenen Liste, damit die Indizes der Datei-Palette stimmen.
			at = Integer.MAX_VALUE - this.extra.size();
			this.extra.add(state);
			this.implied.put(state.name(), at);
		}
		return at;
	}

	private final Map<String, Integer> implied = new TreeMap<>();
	private final List<State> extra = new ArrayList<>();

	/** Der Zustand zu einem Index aus {@link Chunk#state} oder {@link Chunk#overlays}. */
	public State state(int index) {
		int fromEnd = Integer.MAX_VALUE - index;
		return fromEnd < this.extra.size() ? this.extra.get(fromEnd) : this.states.get(index);
	}

	/** Ein Blockzustand als unkomprimiertes NBT mit leerem Wurzelnamen. */
	private static State readState(DataInputStream in) throws IOException {
		int type = in.readUnsignedByte();
		if (type == 0) {
			return AIR;
		}
		if (type != 10) {
			throw new IOException("Blockzustand ist kein NBT-Compound: " + type);
		}
		in.readUTF();
		Object root = readPayload(in, 10, 0);
		Map<?, ?> tag = (Map<?, ?>) root;
		// Ab Speicherversion 8 heißen die Schlüssel id/properties, davor Name/Properties.
		Object name = tag.containsKey("id") ? tag.get("id") : tag.get("Name");
		Object properties = tag.containsKey("properties") ? tag.get("properties") : tag.get("Properties");
		Map<String, String> out = new TreeMap<>();
		if (properties instanceof Map<?, ?> map) {
			map.forEach((key, value) -> out.put(String.valueOf(key), String.valueOf(value)));
		}
		return name == null ? AIR : new State(name.toString(), out);
	}

	private static Object readPayload(DataInputStream in, int type, int depth) throws IOException {
		if (depth > 32) {
			throw new IOException("NBT zu tief verschachtelt");
		}
		switch (type) {
			case 1:
				return in.readByte();
			case 2:
				return in.readShort();
			case 3:
				return in.readInt();
			case 4:
				return in.readLong();
			case 5:
				return in.readFloat();
			case 6:
				return in.readDouble();
			case 7: {
				in.skipNBytes(checked(in.readInt(), 1));
				return "";
			}
			case 8:
				return in.readUTF();
			case 9: {
				int of = in.readUnsignedByte();
				int count = checked(in.readInt(), 1);
				List<Object> list = new ArrayList<>();
				for (int i = 0; i < count; i++) {
					list.add(readPayload(in, of, depth + 1));
				}
				return list;
			}
			case 10: {
				Map<String, Object> map = new TreeMap<>();
				while (true) {
					int of = in.readUnsignedByte();
					if (of == 0) {
						return map;
					}
					String key = in.readUTF();
					map.put(key, readPayload(in, of, depth + 1));
				}
			}
			case 11: {
				in.skipNBytes(checked(in.readInt(), 4));
				return "";
			}
			case 12: {
				in.skipNBytes(checked(in.readInt(), 8));
				return "";
			}
			default:
				throw new IOException("Unbekannter NBT-Typ " + type);
		}
	}

	/** Eine Längenangabe, die zu einem Blockzustand passen kann, in Bytes. */
	private static int checked(int count, int size) throws IOException {
		if (count < 0 || count > 1 << 16) {
			throw new IOException("Unglaubwürdige NBT-Länge " + count);
		}
		return count * size;
	}
}
