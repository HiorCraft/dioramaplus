package dev.hiorcraft.dioramaplus.mixin;

import dev.diorama.render.Pins;
import dev.diorama.waypoint.Waypoint;
import dev.hiorcraft.dioramaplus.BannerColours;
import dev.hiorcraft.dioramaplus.PlusConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wegpunkte als farbiges Quadrat mit den Initialen oder als Vanilla-Kartenbanner statt als Dioramas
 * Stecknadel, wenn
 * {@link PlusConfig#waypointStyle} das sagt. Wegpunkte mit eigenem Bild (Bett, Portal, gewähltes
 * Icon) und Todespunkte behalten Dioramas Zeichnung.
 */
@Pseudo
@Mixin(targets = "dev.diorama.render.Pins", remap = false)
abstract class PinsMixin {
	@Inject(method = "standing(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ldev/diorama/waypoint/Waypoint;FFIFF)V",
		at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void dioramaplus$square(GuiGraphicsExtractor graphics, Waypoint waypoint, float x, float y, int size, float scale, float opacity, CallbackInfo ci) {
		PlusConfig.WaypointStyle style = PlusConfig.get().waypointStyle;
		if (style == null || style == PlusConfig.WaypointStyle.PIN || waypoint.kind == Waypoint.Kind.DEATH || Pins.showsIcon(waypoint)) {
			return;
		}
		// Eine Farbe ganz ohne Alpha ist deckend gemeint, wie bei Dioramas Nadeln.
		int alpha = Math.round((waypoint.color >>> 24 == 0 ? 0xFF : waypoint.color >>> 24) * opacity);
		int colour = alpha << 24 | waypoint.color & 0xFFFFFF;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale * (size >= Pins.LARGE ? 1.5F : 1));
		if (style == PlusConfig.WaypointStyle.BANNER) {
			// Das Banner, das Vanilla auf Karten zeigt, in der Farbe, die der des Wegpunkts am
			// nächsten kommt; sein Fuß steht auf der Stelle.
			Identifier banner = Identifier.withDefaultNamespace(BannerColours.texture(waypoint.color));
			graphics.blit(GuiPipeline.TEXTURED, banner, -4, -8, 0, 0, 8, 8, 8, 8, alpha << 24 | 0xFFFFFF);
		} else {
			Font font = Minecraft.getInstance().font;
			String text = waypoint.label();
			// Die Breite der Tinte: der Vorschub ohne die Lücke nach dem letzten Zeichen.
			int ink = Math.max(0, font.width(text) - 1);
			int width = Math.max(9, ink + 4);
			int left = -(width / 2);
			// Steht über der Stelle, die Unterkante einen Pixel darüber.
			graphics.fill(left, -10, left + width, -1, colour);
			graphics.text(font, text, left + (width - ink) / 2, -9, Pins.alpha(opacity) << 24 | 0xFFFFFF, true);
		}
		graphics.pose().popMatrix();
		ci.cancel();
	}
}
