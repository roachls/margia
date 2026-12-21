package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MusicianOptions;
import org.roach.margia.storage.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class MidiControllerTest {
    Logger logger = LoggerFactory.getLogger(getClass());

    @ParameterizedTest
    @CsvSource({ "2,60,488", "8,60,1988", "2,120,244" })
    void noteOffIsFivePercentOfOneTickBeforeChordEnd(int chordLength, int tempo, int expectedDelayMillis) {
        assertEquals(expectedDelayMillis, MidiController.getNoteOffDelayMillis(chordLength, tempo));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @SuppressWarnings({ "java:S2699", "java:S2925" })
    void testPlayNote() throws InterruptedException {
        Options.getInstance().getMusicOptions().setTempo(160);
        Options.getInstance().getMidiOptions().setUsingExternalMidi(false);
        var mo = new MusicianOptions();
        mo.setDeviceName("Microsoft GS Wavetable Synth");
        Options.getInstance().getMusicians().put(1, mo);
        var controller = MidiController.getInstance();
        controller.scanForMidiOutputDevices();
        for (var note = 48; note < 84; note++) {
            logger.atInfo().setMessage("Playing {}").addArgument(note).log();
            var chord = new Chord(Set.of(note, note + 4, note + 7), 1, 70);
            controller.playChord("Microsoft GS Wavetable Synth", 0, chord);
            controller.playChordsThisTick();
            Thread.sleep(25);
        }
        controller.close();
    }

}
