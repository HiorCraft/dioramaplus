package dev.hiorcraft.dioramaplus.mixin;

import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Diorama zeichnet verfolgte Spieler außerhalb der Sichtweite über Platzhalter-Spieler, die nie
 * eine Entity-ID bekommen. Mods, die Spieler in einer HashMap ablegen (z. B. die Cosmetics des
 * NoRisk Clients beim Abfragen des Skins), stürzen dann mit "Tried to access entity ID before ID
 * assignment" ab. Hier bekommt jeder Platzhalter eine eigene negative ID, die der Server nie
 * vergibt.
 */
@Pseudo
@Mixin(targets = "dev.diorama.TrackedPlayers", remap = false)
abstract class TrackedPlayersMixin {
	@Unique
	private static int dioramaplus$nextId = -0x44500000;

	@Inject(method = "unloaded", at = @At("RETURN"), remap = false, require = 0)
	private static void dioramaplus$giveIds(ClientLevel level, CallbackInfoReturnable<List<RemotePlayer>> cir) {
		for (RemotePlayer player : cir.getReturnValue()) {
			try {
				player.getId();
			} catch (IllegalStateException e) {
				player.setId(dioramaplus$nextId--);
			}
		}
	}
}
