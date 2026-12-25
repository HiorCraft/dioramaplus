package dev.hiorcraft.dioramaplus.xaero;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class XaeroRegionTest {
	private static final int HAS_STATE = 0x1;
	private static final int HAS_OVERLAYS = 0x2;
	private static final int HAS_BIOME = 0x100000;
	private static final int NEW_STATE = 0x200000;
	private static final int NEW_BIOME = 0x400000;
	private static final int HAS_TOP = 0x1000000;

	/** Höhe in den Parametern einer Spalte, Speicherversion 8.8. */
	private static int height(int y) {
		return ((y & 0xFF) << 12) | (((y >> 8) & 0xF) << 25);
	}

	private static void state(DataOutputStream out, String name, String key, String value) throws IOException {
		out.writeByte(10);
		out.writeUTF("");
		out.writeByte(8);
		out.writeUTF("id");
		out.writeUTF(name);
		if (key != null) {
			out.writeByte(10);
			out.writeUTF("properties");
			out.writeByte(8);
			out.writeUTF(key);
			out.writeUTF(value);
			out.writeByte(0);
		}
		out.writeByte(0);
	}

	/** Eine Region mit einem Chunk bei Tile-Chunk (1, 2), Chunk (3, 0) darin. */
	private static byte[] region() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			zip.putNextEntry(new ZipEntry("region.xaero"));
			DataOutputStream out = new DataOutputStream(zip);
			out.writeByte(0xFF);
			out.writeInt((8 << 16) | 8);
			out.writeByte((1 << 4) | 2);
			for (int i = 0; i < 4; i++) {
				for (int j = 0; j < 4; j++) {
					if (i != 3 || j != 0) {
						out.writeInt(-1);
						continue;
					}
					for (int x = 0; x < 16; x++) {
						for (int z = 0; z < 16; z++) {
							if (x == 0 && z == 0) {
								// Sand bei y = -10 unter Wasser bis y = 62, im Fluss.
								out.writeInt(HAS_STATE | NEW_STATE | HAS_OVERLAYS | HAS_BIOME | NEW_BIOME | HAS_TOP | height(-10));
								state(out, "minecraft:sand", null, null);
								out.writeByte(62);
								out.writeByte(1);
								out.writeInt(15 << 11);
								out.writeUTF("minecraft:river");
							} else if (x == 5 && z == 7) {
								// Eine Eichenstufe bei y = 300, Zustand neu, Biom aus der Palette.
								out.writeInt(HAS_STATE | NEW_STATE | HAS_BIOME | height(300));
								state(out, "minecraft:oak_slab", "type", "top");
								out.writeInt(0);
							} else if (x == 15 && z == 15) {
								// Sand aus der Palette.
								out.writeInt(HAS_STATE | height(64));
								out.writeInt(0);
							} else {
								// Der Standardblock: Gras.
								out.writeInt(height(70));
							}
						}
					}
					out.writeByte(1);
					out.writeInt(Integer.MAX_VALUE);
					out.writeByte(30);
				}
			}
			out.flush();
			zip.closeEntry();
		}
		return bytes.toByteArray();
	}

	@Test
	void readsChunkWhereTheFileHasIt() throws IOException {
		XaeroRegion region = XaeroRegion.read(new ByteArrayInputStream(region()), -1, 2);
		assertEquals(1, region.chunkCount());
		int chunkX = -32 + 4 + 3;
		int chunkZ = 64 + 8;
		XaeroRegion.Chunk chunk = region.chunk(chunkX, chunkZ);
		assertNotNull(chunk);
		assertNull(region.chunk(chunkX + 1, chunkZ));
		assertNull(region.chunk(chunkX + 32, chunkZ));

		assertEquals("minecraft:sand", region.state(chunk.state()[0]).name());
		assertEquals(-10, chunk.height()[0]);
		assertEquals(62, chunk.top()[0]);
		assertEquals(1, chunk.overlays()[0].length);
		assertEquals("minecraft:water", region.state(chunk.overlays()[0][0]).name());
		assertEquals("minecraft:river", region.biomes().get(chunk.biome()[0]));

		int slab = (7 << 4) | 5;
		assertEquals(new XaeroRegion.State("minecraft:oak_slab", Map.of("type", "top")), region.state(chunk.state()[slab]));
		assertEquals(300, chunk.height()[slab]);
		assertEquals(300, chunk.top()[slab]);
		assertNull(chunk.overlays()[slab]);
		assertEquals("minecraft:river", region.biomes().get(chunk.biome()[slab]));

		assertEquals("minecraft:sand", region.state(chunk.state()[255]).name());
		assertEquals("minecraft:grass_block", region.state(chunk.state()[1]).name());
		assertEquals(70, chunk.height()[1]);
		assertEquals(-1, chunk.biome()[1]);
	}

	@Test
	void namesRegionFiles() {
		assertArrayEquals(new int[] {-3, 12}, XaeroRegion.coordinates("-3_12.zip"));
		assertNull(XaeroRegion.coordinates("cache_3.xwmc"));
		assertNull(XaeroRegion.coordinates("a_b.zip"));
	}

	@Test
	void findsMapsOfADimension(@TempDir Path base) throws IOException {
		Path dimension = base.resolve("Multiplayer_example.org").resolve("null");
		Path big = Files.createDirectories(dimension.resolve("mw$123"));
		Path small = Files.createDirectories(dimension.resolve("mw$default"));
		Files.createDirectories(dimension.resolve("mw$empty"));
		Files.write(big.resolve("0_0.zip"), region());
		Files.write(big.resolve("-1_2.zip"), region());
		Files.createDirectories(big.resolve("caves").resolve("10"));
		Files.write(small.resolve("0_0.zip"), region());
		Files.writeString(dimension.resolve("dimension_config.txt"), "confirmedMultiworld:mw$123\nMWName:mw$123:Map 1\n");

		List<XaeroMaps.Found> maps = XaeroMaps.find(base, List.of("Multiplayer_other", "Multiplayer_example.org"), "minecraft:overworld");
		assertEquals(List.of("mw$123", "mw$default"), maps.stream().map(XaeroMaps.Found::id).toList());
		assertEquals("Map 1", maps.get(0).name());
		assertEquals(2, maps.get(0).regions());
		assertEquals(List.of(), XaeroMaps.find(base, List.of("Multiplayer_example.org"), "minecraft:the_nether"));
		assertEquals(List.of("DIM-1", "minecraft$the_nether"), XaeroMaps.dimensionFolders("minecraft:the_nether"));
	}
}
