package dev.hiorcraft.dioramaplus;

import dev.hiorcraft.dioramaplus.drawing.ChatShare;
import dev.hiorcraft.dioramaplus.map.MapImport;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Diorama Plus: Karten aus Xaero's World Map in Diorama übernehmen, getrackte Spieler auch neben
 * Xaero's Mods anzeigen und Server, die ständig neue Level-IDs schicken, auf eine Karte festlegen.
 * Wegpunkte aus Xaero's Minimap übernimmt Diorama selbst.
 */
public final class DioramaPlus implements ClientModInitializer {
	public static final String MOD_ID = "dioramaplus";
	public static final Logger LOGGER = LoggerFactory.getLogger("Diorama Plus");

	@Override
	public void onInitializeClient() {
		PlusConfig.get();
		// Erst wenn das Spiel steht: Diorama meldet seine Kanäle in seinem eigenen Start an.
		MapRain.register();
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> TrackerBridge.start());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			TrackerBridge.tick();
			MapImport.tick(client);
			ChatShare.tick(client);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			MapImport.onDisconnect();
			LevelIds.onDisconnect();
			ChatShare.onDisconnect();
		});
		ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, params, time) -> ChatShare.received(message, sender));
		ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || ChatShare.received(message, null));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> PlusCommand.register(dispatcher));
	}
}
