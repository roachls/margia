package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class GeneralMidiInstrumentTest {
	@Test
	void listsAllGeneralMidiLevelOneProgramsInProgramOrder() {
		assertEquals(128, GeneralMidiInstrument.NAMES.size());
		assertEquals("Acoustic Grand Piano", GeneralMidiInstrument.NAMES.get(0));
		assertEquals("Gunshot", GeneralMidiInstrument.NAMES.get(127));
	}

	@Test
	void musicianInstrumentProgramDefaultsToTheDeviceAndValidatesPrograms() {
		var options = new MusicianOptions();
		assertEquals(-1, options.getInstrumentProgram());

		options.setInstrumentProgram(0);
		assertEquals(0, options.getInstrumentProgram());
		assertEquals(0, options.copy(1).getInstrumentProgram());

		assertThrows(IllegalArgumentException.class, () -> options.setInstrumentProgram(-2));
		assertThrows(IllegalArgumentException.class, () -> options.setInstrumentProgram(128));
	}
}
