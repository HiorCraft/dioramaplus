package dev.hiorcraft.dioramaplus.drawing;

import com.mojang.authlib.GameProfile;
import dev.hiorcraft.dioramaplus.DioramaPlus;
import dev.hiorcraft.dioramaplus.PlusConfig;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/**
 * Zeichnungen per Privatnachricht an einen Spieler, der das Addon auch hat. Gesendet wird mit dem
 * Flüsterbefehl des Servers ({@code shareCommand} in der Einstellung, sonst {@code msg}), wenige
 * Nachrichten mit Abstand. Beim Empfänger verschwinden die Zeilen aus dem Chat, und sobald alle
 * da sind, steht dort ein Angebot zum Importieren. Importiert wird nur auf Klick. Nur Client-Thread.
 */
public final class ChatShare {
	/** Ticks zwischen zwei Nachrichten. */
	private static final int SEND_GAP = 30;
	private static final int MAX_OFFERS = 8;
	private static final long OFFER_MS = 10 * 60_000;

	private record Offer(DrawingPack pack, String sender, long at) {
	}

	private static final ChatParts.Assembler ASSEMBLER = new ChatParts.Assembler();
	private static final Map<String, Offer> OFFERS = new LinkedHashMap<>();
	/** Kennungen eigener Sendungen: der Server zeigt dem Absender seine Flüsternachricht auch. */
	private static final Set<String> OWN = new HashSet<>();
	private static final Deque<String> OUTGOING = new ArrayDeque<>();
	private static int wait;

	private ChatShare() {
	}

	/** Die letzten {@code count} eigenen Zeichnungen der Dimension, älteste zuerst, oder null ohne bekannte Welt. */
	public static DrawingPack latest(Minecraft mc, int count) {
		DrawingPack all = DrawingShare.collect(mc);
		if (all == null) {
			return null;
		}
		int from = Math.max(0, all.drawings.size() - count);
		return new DrawingPack(all.dimension, new ArrayList<>(all.drawings.subList(from, all.drawings.size())));
	}

	/** Ob gerade noch Nachrichten einer Sendung ausstehen. */
	public static boolean sending() {
		return !OUTGOING.isEmpty();
	}

	/** Reiht die Nachrichten ein und gibt zurück, wie viele es sind. Vorher {@link ChatParts#partsFor} prüfen. */
	public static int send(String player, DrawingPack pack) {
		String id = Integer.toString(ThreadLocalRandom.current().nextInt(36 * 36 * 36, 36 * 36 * 36 * 36), 36);
		OWN.add(id);
		String command = PlusConfig.get().shareCommand;
		if (command == null || command.isBlank()) {
			command = "msg";
		}
		List<String> parts = ChatParts.split(pack.toChatPayload(), id);
		for (String part : parts) {
			OUTGOING.add(command.strip() + " " + player + " " + part);
		}
		return parts.size();
	}

	/** Jeden Client-Tick. */
	public static void tick(Minecraft mc) {
		if (wait > 0) {
			wait--;
		}
		ClientPacketListener connection = mc.getConnection();
		if (connection == null) {
			OUTGOING.clear();
			return;
		}
		if (wait == 0 && !OUTGOING.isEmpty()) {
			connection.sendCommand(OUTGOING.poll());
			wait = SEND_GAP;
		}
	}

	public static void onDisconnect() {
		OUTGOING.clear();
		OWN.clear();
		OFFERS.clear();
		ASSEMBLER.clear();
	}

	/**
	 * Eine Chatzeile kam an. Gibt zurück, ob sie angezeigt werden soll: ein Teil einer Sendung
	 * nicht. {@code sender} ist bei Chat von Spielern bekannt, bei Zeilen von Plugins null.
	 */
	public static boolean received(Component message, GameProfile sender) {
		String line = message.getString();
		ChatParts.Part part = ChatParts.find(line);
		if (part == null) {
			return true;
		}
		if (OWN.contains(part.id())) {
			return false;
		}
		String payload = ASSEMBLER.add(part, System.currentTimeMillis());
		if (payload == null) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return false;
		}
		DrawingPack pack;
		try {
			pack = DrawingPack.parseChatPayload(payload);
		} catch (IOException | RuntimeException e) {
			DioramaPlus.LOGGER.warn("Geteilte Zeichnungen aus dem Chat sind nicht lesbar: {}", e.toString());
			mc.player.sendSystemMessage(Component.translatable("dioramaplus.share.broken").withStyle(ChatFormatting.RED));
			return false;
		}
		if (pack.drawings.isEmpty()) {
			return false;
		}
		String from = sender != null ? sender.name() : senderIn(mc, line);
		long now = System.currentTimeMillis();
		OFFERS.values().removeIf(offer -> now - offer.at() > OFFER_MS);
		while (OFFERS.size() >= MAX_OFFERS) {
			OFFERS.remove(OFFERS.keySet().iterator().next());
		}
		OFFERS.put(part.id(), new Offer(pack, from, now));
		String command = "/dioramaplus drawings accept " + part.id();
		MutableComponent accept = Component.literal("[").append(Component.translatable("dioramaplus.share.accept")).append("]")
			.withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent.RunCommand(command))
				.withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
		mc.player.sendSystemMessage(Component.translatable("dioramaplus.share.offer", from, pack.drawings.size(), pack.dimension).append(" ").append(accept));
		return false;
	}

	/** Wer geflüstert hat, wenn der Server es als eigene Zeile schickt: der Spieler, dessen Name davor steht. */
	private static String senderIn(Minecraft mc, String line) {
		ClientPacketListener connection = mc.getConnection();
		int marker = line.indexOf("DPS:");
		String before = marker < 0 ? line : line.substring(0, marker);
		String own = mc.player == null ? "" : mc.player.getGameProfile().name();
		String found = "?";
		if (connection != null) {
			for (PlayerInfo info : connection.getOnlinePlayers()) {
				String name = info.getProfile().name();
				// Der längste passende Name: "Max" steckt auch in "Max123".
				if (!name.equals(own) && before.contains(name) && name.length() > (found.equals("?") ? 0 : found.length())) {
					found = name;
				}
			}
		}
		return found;
	}

	/** Die Kennungen der Angebote, die noch gelten. */
	public static List<String> offers() {
		return List.copyOf(OFFERS.keySet());
	}

	/** Importiert ein Angebot. Null, wenn es das nicht (mehr) gibt oder Diorama die Welt nicht kennt. */
	public static DrawingShare.Imported accept(Minecraft mc, String id) {
		Offer offer = OFFERS.get(id);
		if (offer == null || System.currentTimeMillis() - offer.at() > OFFER_MS) {
			OFFERS.remove(id);
			return null;
		}
		DrawingShare.Imported imported = DrawingShare.add(mc, offer.pack());
		if (imported != null) {
			OFFERS.remove(id);
		}
		return imported;
	}
}
