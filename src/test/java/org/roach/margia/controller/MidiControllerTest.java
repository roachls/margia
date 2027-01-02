package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.roach.margia.model.Chord;
import org.roach.margia.model.MidiOptions;
import org.roach.margia.model.MusicianOptions;
import org.roach.margia.storage.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class MidiControllerTest {
    Logger logger = LoggerFactory.getLogger(getClass());

    @Test
    void programChangeIsSentOnlyWhenInstrumentChanges() {
        var controller = MidiController.getInstance();
        var messages = new ArrayList<ShortMessage>();
        Receiver receiver = new Receiver() {
            @Override
            public void send(javax.sound.midi.MidiMessage message, long timeStamp) {
                messages.add((ShortMessage) message);
            }

            @Override
            public void close() { /* unnecessary */ }
        };

        controller.sendProgramChangeIfChanged(receiver, "test-output-program-cache", 15, 10);
        controller.sendProgramChangeIfChanged(receiver, "test-output-program-cache", 15, 10);
        controller.sendProgramChangeIfChanged(receiver, "test-output-program-cache", 15, 11);

        assertEquals(2, messages.size());
        assertEquals(10, messages.get(0).getData1());
        assertEquals(11, messages.get(1).getData1());
    }

    @Test
    void externalTimingAndMidiTimecodeAreMutuallyExclusive() {
        var midiOptions = new MidiOptions();
        midiOptions.setUsingExternalMidi(true);

        midiOptions.setUsingExternalTiming(true);
        assertFalse(midiOptions.isSendingMidiTimecode());

        midiOptions.setSendingMidiTimecode(true);
        assertFalse(midiOptions.isUsingExternalTiming());
    }

    @Test
    void allNotesOffIsSentOnEveryChannelToEveryReceiver() {
        var messagesByReceiver = List.of(new ArrayList<ShortMessage>(), new ArrayList<ShortMessage>());
        var receivers = messagesByReceiver.stream().<Receiver>map(messages -> new Receiver() {
            @Override
            public void send(javax.sound.midi.MidiMessage message, long timeStamp) {
                messages.add((ShortMessage) message);
            }

            @Override
            public void close() { /* unnecessary */ }
        }).toList();

        MidiController.sendAllNotesOff(receivers);

        for (var messages : messagesByReceiver) {
            assertEquals(16, messages.size());
            for (int channel = 0; channel < 16; channel++) {
                var message = messages.get(channel);
                assertEquals(ShortMessage.CONTROL_CHANGE, message.getCommand());
                assertEquals(channel, message.getChannel());
                assertEquals(123, message.getData1());
                assertEquals(0, message.getData2());
            }
        }
    }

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
