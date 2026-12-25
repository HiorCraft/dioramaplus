package dev.hiorcraft.dioramaplus.drawing;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

/**
 * Zeichnungen einer Dimension zum Weitergeben: als JSON-Datei oder als Code für die
 * Zwischenablage ({@code DP1:} und das JSON, komprimiert und in Base64). Die Punkte stehen wie in
 * Diorama im Kartenraum, mit der Richtung, in die die Karte beim Zeichnen zeigte; damit liegen sie
 * bei jedem Spieler über demselben Boden. Ohne Minecraft- und Diorama-Typen, damit es sich ohne
 * Spiel testen lässt.
 */
public final class DrawingPack {
	public static final String CODE_PREFIX = "DP1:";
	public static final int FORMAT = 1;
	/** Was ein Import höchstens annimmt: eine Datei von jemand anderem ist nicht vertrauenswürdig. */
	public static final int MAX_DRAWINGS = 2000;
	public static final int MAX_POINTS = 200_000;
	public static final int MAX_TEXT = 256;
	private static final int MAX_JSON_BYTES = 16 << 20;
	private static final Set<String> KINDS = Set.of("STROKE", "AREA", "NOTE");
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	/** Eine Zeichnung. {@code kind} ist STROKE, AREA oder NOTE; {@code points} sind u0, v0, u1, v1, ... */
	public static final class Item {
		public String kind = "STROKE";
		public int color;
		public int turns;
		public double[] points = new double[0];
		public String text = "";

		public Item() {
		}

		public Item(String kind, int color, int turns, double[] points, String text) {
			this.kind = kind;
			this.color = color;
			this.turns = turns;
			this.points = points;
			this.text = text;
		}

		/** Ob sie dasselbe zeigt wie {@code other}. */
		public boolean same(Item other) {
			return this.kind.equals(other.kind) && this.color == other.color && Math.floorMod(this.turns, 4) == Math.floorMod(other.turns, 4)
				&& this.text.equals(other.text) && Arrays.equals(this.points, other.points);
		}
	}

	public int format = FORMAT;
	/** Die Dimension, in der gezeichnet wurde, etwa {@code minecraft:overworld}. */
	public String dimension = "";
	public List<Item> drawings = new ArrayList<>();

	public DrawingPack() {
	}

	public DrawingPack(String dimension, List<Item> drawings) {
		this.dimension = dimension;
		this.drawings = drawings;
	}

	/** Auf Hundertstel Blöcke: genauer zeichnet niemand, und der Code wird deutlich kürzer. */
	public static double rounded(double value) {
		return Math.round(value * 100.0) / 100.0;
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public String toCode() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DeflaterOutputStream out = new DeflaterOutputStream(bytes, new Deflater(Deflater.BEST_COMPRESSION))) {
			out.write(this.toJson().getBytes(StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return CODE_PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
	}

	/**
	 * Liest einen Code oder das JSON einer Datei und lässt nur durch, was eine Zeichnung sein kann.
	 *
	 * @throws IOException mit einer Meldung für den Spieler, wenn es keins von beiden ist
	 */
	public static DrawingPack parse(String input) throws IOException {
		String text = input == null ? "" : input.strip();
		if (text.startsWith(CODE_PREFIX)) {
			text = inflate(text.substring(CODE_PREFIX.length()).strip());
		}
		if (!text.startsWith("{")) {
			throw new IOException("Weder ein Zeichnungs-Code noch eine Zeichnungs-Datei");
		}
		DrawingPack pack;
		try {
			pack = GSON.fromJson(text, DrawingPack.class);
		} catch (JsonParseException e) {
			throw new IOException("Die Zeichnungen sind nicht lesbar");
		}
		if (pack == null || pack.drawings == null) {
			throw new IOException("Darin stehen keine Zeichnungen");
		}
		if (pack.format > FORMAT) {
			throw new IOException("Mit einer neueren Version von Diorama Plus exportiert");
		}
		if (pack.dimension == null) {
			pack.dimension = "";
		}
		if (pack.drawings.size() > MAX_DRAWINGS) {
			throw new IOException("Zu viele Zeichnungen (" + pack.drawings.size() + ")");
		}
		List<Item> valid = new ArrayList<>();
		int points = 0;
		for (Item item : pack.drawings) {
			if (!valid(item)) {
				continue;
			}
			points += item.points.length / 2;
			if (points > MAX_POINTS) {
				throw new IOException("Zu viele Punkte");
			}
			valid.add(item);
		}
		pack.drawings = valid;
		return pack;
	}

	/**
	 * Für den Chat, wo jedes Zeichen zählt: binär statt JSON, die Punkte auf Zehntel Blöcke und als
	 * Abstand zum vorigen, komprimiert, in Base64 ohne die Zeichen, an denen sich Chat-Filter stoßen.
	 */
	public String toChatPayload() {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (java.io.DataOutputStream out = new java.io.DataOutputStream(new DeflaterOutputStream(bytes, new Deflater(Deflater.BEST_COMPRESSION)))) {
			out.writeByte(FORMAT);
			out.writeUTF(this.dimension);
			writeVarInt(out, this.drawings.size());
			for (Item item : this.drawings) {
				out.writeByte(switch (item.kind) {
					case "AREA" -> 1;
					case "NOTE" -> 2;
					default -> 0;
				});
				out.writeByte(Math.floorMod(item.turns, 4));
				out.writeByte(item.color >> 16);
				out.writeByte(item.color >> 8);
				out.writeByte(item.color);
				writeVarInt(out, item.points.length / 2);
				long lastU = 0;
				long lastV = 0;
				for (int i = 0; i + 1 < item.points.length; i += 2) {
					long u = Math.round(item.points[i] * 10);
					long v = Math.round(item.points[i + 1] * 10);
					writeVarLong(out, zigzag(u - lastU));
					writeVarLong(out, zigzag(v - lastV));
					lastU = u;
					lastV = v;
				}
				out.writeUTF(item.text);
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
	}

	/** Liest, was {@link #toChatPayload} schrieb, mit denselben Grenzen wie {@link #parse}. */
	public static DrawingPack parseChatPayload(String payload) throws IOException {
		byte[] packed;
		try {
			packed = Base64.getUrlDecoder().decode(payload);
		} catch (IllegalArgumentException e) {
			throw new IOException("Die geteilten Zeichnungen sind beschädigt");
		}
		DrawingPack pack = new DrawingPack();
		try (java.io.DataInputStream in = new java.io.DataInputStream(new java.util.zip.InflaterInputStream(new java.io.ByteArrayInputStream(packed)))) {
			if (in.readUnsignedByte() != FORMAT) {
				throw new IOException("Mit einer anderen Version von Diorama Plus geteilt");
			}
			pack.dimension = in.readUTF();
			int count = readVarInt(in);
			if (count < 0 || count > MAX_DRAWINGS) {
				throw new IOException("Zu viele Zeichnungen");
			}
			int total = 0;
			for (int n = 0; n < count; n++) {
				int kind = in.readUnsignedByte();
				Item item = new Item();
				item.kind = kind == 1 ? "AREA" : kind == 2 ? "NOTE" : "STROKE";
				item.turns = in.readUnsignedByte() & 3;
				item.color = 0xFF000000 | in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
				int points = readVarInt(in);
				total += points;
				if (points < 0 || total > MAX_POINTS) {
					throw new IOException("Zu viele Punkte");
				}
				item.points = new double[points * 2];
				long u = 0;
				long v = 0;
				for (int i = 0; i < points; i++) {
					u += unzigzag(readVarLong(in));
					v += unzigzag(readVarLong(in));
					item.points[i * 2] = u / 10.0;
					item.points[i * 2 + 1] = v / 10.0;
				}
				item.text = in.readUTF();
				if (valid(item)) {
					pack.drawings.add(item);
				}
			}
		} catch (IOException e) {
			throw e instanceof java.io.EOFException || e instanceof java.util.zip.ZipException ? new IOException("Die geteilten Zeichnungen sind beschädigt") : e;
		}
		return pack;
	}

	private static long zigzag(long value) {
		return value << 1 ^ value >> 63;
	}

	private static long unzigzag(long value) {
		return value >>> 1 ^ -(value & 1);
	}

	private static void writeVarInt(java.io.DataOutputStream out, int value) throws IOException {
		writeVarLong(out, value & 0xFFFFFFFFL);
	}

	private static void writeVarLong(java.io.DataOutputStream out, long value) throws IOException {
		while ((value & ~0x7FL) != 0) {
			out.writeByte((int) (value & 0x7F) | 0x80);
			value >>>= 7;
		}
		out.writeByte((int) value);
	}

	private static int readVarInt(java.io.DataInputStream in) throws IOException {
		long value = readVarLong(in);
		if (value < 0 || value > Integer.MAX_VALUE) {
			throw new IOException("Die geteilten Zeichnungen sind beschädigt");
		}
		return (int) value;
	}

	private static long readVarLong(java.io.DataInputStream in) throws IOException {
		long value = 0;
		for (int shift = 0; shift < 64; shift += 7) {
			int next = in.readUnsignedByte();
			value |= (long) (next & 0x7F) << shift;
			if ((next & 0x80) == 0) {
				return value;
			}
		}
		throw new IOException("Die geteilten Zeichnungen sind beschädigt");
	}

	private static boolean valid(Item item) {
		if (item == null || item.kind == null || !KINDS.contains(item.kind) || item.points == null || item.points.length % 2 != 0) {
			return false;
		}
		if (item.text == null) {
			item.text = "";
		}
		if (item.text.length() > MAX_TEXT) {
			item.text = item.text.substring(0, MAX_TEXT);
		}
		for (double value : item.points) {
			// Weiter als die Welt reicht nichts.
			if (!Double.isFinite(value) || Math.abs(value) > 1.0e8) {
				return false;
			}
		}
		int count = item.points.length / 2;
		item.color |= 0xFF000000;
		return switch (item.kind) {
			case "STROKE" -> count >= 2;
			case "AREA" -> count >= 3;
			default -> count == 1 && !item.text.isBlank();
		};
	}

	private static String inflate(String base64) throws IOException {
		byte[] packed;
		try {
			packed = Base64.getMimeDecoder().decode(base64);
		} catch (IllegalArgumentException e) {
			throw new IOException("Der Zeichnungs-Code ist beschädigt");
		}
		Inflater inflater = new Inflater();
		inflater.setInput(packed);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		try {
			while (!inflater.finished()) {
				int read = inflater.inflate(buffer);
				if (read == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
					throw new IOException("Der Zeichnungs-Code ist unvollständig");
				}
				out.write(buffer, 0, read);
				if (out.size() > MAX_JSON_BYTES) {
					throw new IOException("Der Zeichnungs-Code ist zu groß");
				}
			}
		} catch (DataFormatException e) {
			throw new IOException("Der Zeichnungs-Code ist beschädigt");
		} finally {
			inflater.end();
		}
		return out.toString(StandardCharsets.UTF_8).strip();
	}
}
