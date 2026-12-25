package dev.hiorcraft.dioramaplus.drawing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatPartsTest {
	private static DrawingPack pack(int strokePoints) {
		double[] points = new double[strokePoints * 2];
		for (int i = 0; i < strokePoints; i++) {
			points[i * 2] = -1234.5 + i * 1.3;
			points[i * 2 + 1] = 987.6 + Math.sin(i / 5.0) * 20;
		}
		return new DrawingPack("minecraft:overworld", List.of(
			new DrawingPack.Item("STROKE", 0xFFFF0000, 1, points, ""),
			new DrawingPack.Item("NOTE", 0xFF0000FF, 3, new double[] {5, -6.5}, "Basis äöü")));
	}

	@Test
	void payloadComesBackToATenthOfABlock() throws IOException {
		DrawingPack pack = pack(40);
		DrawingPack read = DrawingPack.parseChatPayload(pack.toChatPayload());
		assertEquals("minecraft:overworld", read.dimension);
		assertEquals(2, read.drawings.size());
		DrawingPack.Item stroke = read.drawings.get(0);
		assertEquals("STROKE", stroke.kind);
		assertEquals(0xFFFF0000, stroke.color);
		assertEquals(1, stroke.turns);
		assertEquals(80, stroke.points.length);
		for (int i = 0; i < 80; i++) {
			assertEquals(pack.drawings.get(0).points[i], stroke.points[i], 0.051);
		}
		assertEquals("Basis äöü", read.drawings.get(1).text);
		assertEquals(-6.5, read.drawings.get(1).points[1]);
		// Noch einmal geteilt bleibt es dasselbe, damit ein zweiter Import nichts verdoppelt.
		assertTrue(DrawingPack.parseChatPayload(read.toChatPayload()).drawings.get(0).same(stroke));
	}

	@Test
	void aSimpleDrawingFitsOneMessage() {
		DrawingPack line = new DrawingPack("minecraft:overworld", List.of(new DrawingPack.Item("STROKE", 0xFF00FF00, 0, new double[] {0, 0, 500, -300}, "")));
		List<String> messages = ChatParts.split(line.toChatPayload(), "ab12");
		assertEquals(1, messages.size());
		assertTrue(("msg Sechzehn_Zeichen " + messages.get(0)).length() <= 256);
	}

	@Test
	void partsAssembleInAnyOrderAroundWhatTheServerAdds() throws IOException {
		DrawingPack pack = pack(150);
		String payload = pack.toChatPayload();
		List<String> messages = ChatParts.split(payload, "zz9a");
		assertTrue(messages.size() > 1, "braucht mehrere Nachrichten");
		for (String message : messages) {
			assertTrue(("msg Sechzehn_Zeichen " + message).length() <= 256);
		}
		ChatParts.Assembler assembler = new ChatParts.Assembler();
		List<String> reversed = new ArrayList<>(messages).reversed();
		String whole = null;
		for (int i = 0; i < reversed.size(); i++) {
			ChatParts.Part part = ChatParts.find("[Steve -> mir] " + reversed.get(i) + " ");
			assertNotNull(part);
			whole = assembler.add(part, 1000 + i);
			assertEquals(i == reversed.size() - 1, whole != null);
		}
		assertEquals(payload, whole);
		assertEquals(2, DrawingPack.parseChatPayload(whole).drawings.size());
	}

	@Test
	void ignoresWhatIsNoPartAndForgetsStaleOnes() {
		assertNull(ChatParts.find("hallo zusammen"));
		assertNull(ChatParts.find("DPS:ab12:4/3:AAAA"));
		assertNull(ChatParts.find("DPS:ab12:1/9:AAAA"));
		ChatParts.Assembler assembler = new ChatParts.Assembler();
		assertNull(assembler.add(new ChatParts.Part("ab12", 1, 2, "AA"), 0));
		assertNull(assembler.add(new ChatParts.Part("ab12", 2, 2, "BB"), 120_000));
		assertEquals("AABB", assembler.add(new ChatParts.Part("ab12", 1, 2, "AA"), 120_001));
		assertThrows(IOException.class, () -> DrawingPack.parseChatPayload("AAAA"));
		assertThrows(IOException.class, () -> DrawingPack.parseChatPayload("!!"));
	}
}
