package dev.hiorcraft.dioramaplus;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Eine Karte pro Serveradresse statt einer pro Level-ID. Diorama legt für jede Level-ID, die ein
 * Server über Xaero's Kanäle schickt, eine eigene Karte an. Das ist richtig für ein Netzwerk mit
 * mehreren Welten hinter einer Adresse. Schickt ein Server aber für dieselbe Welt immer wieder
 * andere IDs (nach einem Neustart, pro Region-Server, je nach Plugin), entsteht jedes Mal eine
 * neue, leere Karte. Für solche Adressen lässt sich die ID abschalten: Diorama benennt die Welt
 * dann nur nach der Adresse, und die Dimensionen bleiben wie immer getrennt.
 */
public final class LevelIds {
	private static volatile Integer lastSeen;

	private LevelIds() {
	}

	/** Die Adresse des Servers, wie sie in der Einstellung steht, oder null außerhalb eines Servers. */
	public static String address() {
		Minecraft mc = Minecraft.getInstance();
		ServerData data = mc.getCurrentServer();
		return data == null || mc.getSingleplayerServer() != null ? null : data.ip.trim().toLowerCase(Locale.ROOT);
	}

	/** Ob Diorama diese ID vom Server, auf dem der Spieler ist, nicht sehen soll. Vom Mixin. */
	public static boolean ignored(int id) {
		lastSeen = id;
		String address = address();
		return address != null && PlusConfig.get().ignoreLevelIds.contains(address);
	}

	/** Die letzte ID, die der Server geschickt hat, oder null. */
	public static Integer lastSeen() {
		return lastSeen;
	}

	static void onDisconnect() {
		lastSeen = null;
	}

	/** Stellt für die Adresse ein, ob ihre IDs ignoriert werden. Gilt ab dem nächsten Verbinden. */
	public static void ignore(String address, boolean ignore) {
		PlusConfig config = PlusConfig.get();
		if (ignore ? config.ignoreLevelIds.add(address) : config.ignoreLevelIds.remove(address)) {
			config.save();
		}
	}
}
