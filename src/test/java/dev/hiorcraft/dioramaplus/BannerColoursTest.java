package dev.hiorcraft.dioramaplus;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BannerColoursTest {
	@Test
	void plainColours() {
		assertEquals("white", BannerColours.nearest(0xFFFFFF));
		assertEquals("black", BannerColours.nearest(0x000000));
		assertEquals("red", BannerColours.nearest(0xC02020));
		assertEquals("blue", BannerColours.nearest(0x3040B0));
		assertEquals("yellow", BannerColours.nearest(0xFFE040));
	}

	@Test
	void alphaIsIgnored() {
		assertEquals(BannerColours.nearest(0x3AB3DA), BannerColours.nearest(0x803AB3DA));
		assertEquals("textures/map/decorations/light_blue_banner.png", BannerColours.texture(0xFF3AB3DA));
	}
}
