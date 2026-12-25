package dev.hiorcraft.dioramaplus.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.diorama.Settings;
import dev.hiorcraft.dioramaplus.LookLabels;
import dev.hiorcraft.dioramaplus.PlusConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Labels der Wegpunkte in der Welt nur beim Anschauen; siehe {@link LookLabels}. Diorama baut den
 * vollen Text „Name · 123 m“ (dafür gilt hier seine Einstellung als „immer“), und der wird vor dem
 * Messen der Breite gekürzt oder, wenn das Fadenkreuz woanders ist, ganz weggenommen.
 */
@Pseudo
@Mixin(targets = "dev.diorama.waypoint.WaypointHud", remap = false)
abstract class WaypointHudMixin {
	/** Dioramas {@code NAME_RADIUS}: so nah am Fadenkreuz gilt ein Wegpunkt als angeschaut. */
	@Unique
	private static final double DIORAMAPLUS_LOOK_RADIUS = 40;
	@Unique
	private static double dioramaplus$fromCrosshair;

	@Unique
	private static LookLabels.Mode dioramaplus$mode() {
		LookLabels.Mode mode = PlusConfig.get().waypointLookLabel;
		return mode == null ? LookLabels.Mode.OFF : mode;
	}

	@ModifyExpressionValue(method = "extractRenderState", remap = false, require = 0,
		at = @At(value = "FIELD", target = "Ldev/diorama/Settings;waypointLabels:Ldev/diorama/Settings$WaypointLabels;", remap = false))
	private Settings.WaypointLabels dioramaplus$fullText(Settings.WaypointLabels labels) {
		return dioramaplus$mode() == LookLabels.Mode.OFF ? labels : Settings.WaypointLabels.ALWAYS;
	}

	@ModifyExpressionValue(method = "extractRenderState", remap = false, require = 0,
		at = @At(value = "INVOKE", target = "Ljava/lang/Math;hypot(DD)D", remap = false))
	private double dioramaplus$fromCrosshair(double distance) {
		dioramaplus$fromCrosshair = distance;
		return distance;
	}

	@ModifyVariable(method = "extractRenderState", name = "text", remap = false, require = 0,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"))
	private String dioramaplus$label(String text) {
		return text == null ? null : LookLabels.label(dioramaplus$mode(), text, dioramaplus$fromCrosshair < DIORAMAPLUS_LOOK_RADIUS);
	}

	/** Ein leeres Label ist für Diorama keins: sonst bliebe sein dunkler Hintergrund als Fleck stehen. */
	@ModifyVariable(method = "extractRenderState", name = "text", remap = false, require = 0,
		at = @At(value = "INVOKE", target = "Ldev/diorama/render/Pins;standing(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ldev/diorama/waypoint/Waypoint;FFIFF)V", remap = false))
	private String dioramaplus$noEmptyLabel(String text) {
		return text != null && text.isEmpty() ? null : text;
	}
}
