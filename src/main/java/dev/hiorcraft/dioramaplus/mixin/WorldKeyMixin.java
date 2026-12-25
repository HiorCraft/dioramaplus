package dev.hiorcraft.dioramaplus.mixin;

import dev.hiorcraft.dioramaplus.LevelIds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lässt Diorama die Level-ID eines Servers nicht sehen, wenn der Spieler das für ihn eingestellt
 * hat; siehe {@link LevelIds}.
 */
@Pseudo
@Mixin(targets = "dev.diorama.WorldKey", remap = false)
abstract class WorldKeyMixin {
	@Inject(method = "serverLevelId(I)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void dioramaplus$ignoreLevelId(int id, CallbackInfo ci) {
		if (LevelIds.ignored(id)) {
			ci.cancel();
		}
	}
}
