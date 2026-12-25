package dev.hiorcraft.dioramaplus.drawing;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

class DrawingPackTest {
	private static DrawingPack sample() {
		return new DrawingPack("minecraft:overworld", List.of(
			new DrawingPack.Item("STROKE", 0xFFFF0000, 1, new double[] {1.25, -2.5, 300, 400.75}, ""),
			new DrawingPack.Item("AREA", 0xFF00FF00, 0, new double[] {0, 0, 10, 0, 10, 10}, ""),
			new DrawingPack.Item("NOTE", 0xFF0000FF, 3, new double[] {5, 6}, "Basis \"Nord\" äöü")));
	}

	@Test
	void codeAndJsonComeBackTheSame() throws IOException {
		DrawingPack pack = sample();
		String code = pack.toCode();
		assertTrue(code.startsWith(DrawingPack.CODE_PREFIX));
		for (String text : List.of(code, "  " + code + "\n", pack.toJson())) {
			DrawingPack read = DrawingPack.parse(text);
			assertEquals("minecraft:overworld", read.dimension);
			assertEquals(3, read.drawings.size());
			for (int i = 0; i < 3; i++) {
				assertTrue(pack.drawings.get(i).same(read.drawings.get(i)));
			}
			assertArrayEquals(new double[] {1.25, -2.5, 300, 400.75}, read.drawings.get(0).points);
			assertEquals("Basis \"Nord\" äöü", read.drawings.get(2).text);
		}
	}

	@Test
	void dropsWhatIsNoDrawing() throws IOException {
		String json = "{\"format\":1,\"dimension\":\"minecraft:overworld\",\"drawings\":["
			+ "{\"kind\":\"STROKE\",\"color\":255,\"points\":[1,2]},"
			+ "{\"kind\":\"AREA\",\"points\":[1,2,3,4]},"
			+ "{\"kind\":\"NOTE\",\"points\":[1,2],\"text\":\" \"},"
			+ "{\"kind\":\"BOMB\",\"points\":[1,2,3,4]},"
			+ "{\"kind\":\"STROKE\",\"points\":[1,2,3]},"
			+ "{\"kind\":\"STROKE\",\"points\":[1,2,1e300,4]},"
			+ "null,"
			+ "{\"kind\":\"STROKE\",\"color\":255,\"points\":[1,2,3,4]}]}";
		DrawingPack read = DrawingPack.parse(json);
		assertEquals(1, read.drawings.size());
		assertEquals(0xFF0000FF, read.drawings.get(0).color);
		assertEquals("", read.drawings.get(0).text);
	}

	@Test
	void refusesWhatIsNoPack() {
		assertThrows(IOException.class, () -> DrawingPack.parse("hallo"));
		assertThrows(IOException.class, () -> DrawingPack.parse(""));
		assertThrows(IOException.class, () -> DrawingPack.parse("DP1:!!!"));
		assertThrows(IOException.class, () -> DrawingPack.parse("DP1:AAAA"));
		assertThrows(IOException.class, () -> DrawingPack.parse("{\"format\":99,\"drawings\":[]}"));
		assertThrows(IOException.class, () -> DrawingPack.parse("{\"drawings\":5}"));
		String code = sample().toCode();
		assertThrows(IOException.class, () -> DrawingPack.parse(code.substring(0, code.length() / 2)));
	}

	@Test
	void fileNamesStayInTheFolder() {
		assertEquals("basis.json", DrawingShare.fileName("basis.json"));
		assertEquals("_.._evil.json", DrawingShare.fileName("../../evil"));
		assertEquals("C_Users_x.json", DrawingShare.fileName("C:\\Users\\x"));
		assertEquals("zeichnungen.json", DrawingShare.fileName("  "));
	}
}
