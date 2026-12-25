package dev.hiorcraft.dioramaplus.mixin;

import dev.hiorcraft.dioramaplus.PlusConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Köpfe auf dem Radar ganz ohne Rahmen, wenn {@link PlusConfig#radarOutline} aus ist. Diorama selbst
 * kann den Rahmen nur schwarz statt in der Farbe der Mob-Art zeichnen. Der Schatten bleibt.
 */
@Pseudo
@Mixin(targets = "dev.diorama.render.Radar", remap = false)
abstract class RadarMixin {
	/** {@code outline} ist der siebte Parameter von {@code pixelFrame}. */
	@ModifyVariable(method = "pixelFrame", at = @At("HEAD"), argsOnly = true, index = 6, remap = false, require = 0)
	private static int dioramaplus$noOutline(int outline) {
		return PlusConfig.get().radarOutline ? outline : 0;
	}
}
