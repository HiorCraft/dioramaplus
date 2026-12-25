package dev.hiorcraft.dioramaplus;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.hiorcraft.dioramaplus.LookLabels.Mode;
import org.junit.jupiter.api.Test;

class LookLabelsTest {
	private static final String FULL = "Basis · Lager · 123 m";

	@Test
	void offKeepsDioramasText() {
		assertEquals(FULL, LookLabels.label(Mode.OFF, FULL, false));
	}

	@Test
	void nothingUnlessLooking() {
		for (Mode mode : new Mode[] {Mode.NAME, Mode.NAME_DISTANCE, Mode.DISTANCE}) {
			assertEquals("", LookLabels.label(mode, FULL, false));
		}
	}

	@Test
	void partsWhenLooking() {
		assertEquals("Basis · Lager", LookLabels.label(Mode.NAME, FULL, true));
		assertEquals(FULL, LookLabels.label(Mode.NAME_DISTANCE, FULL, true));
		assertEquals("123 m", LookLabels.label(Mode.DISTANCE, FULL, true));
	}

	@Test
	void distanceOnlyText() {
		assertEquals("", LookLabels.label(Mode.NAME, "5 m", true));
		assertEquals("5 m", LookLabels.label(Mode.DISTANCE, "5 m", true));
	}
}
