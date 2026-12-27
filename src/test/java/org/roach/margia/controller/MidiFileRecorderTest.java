package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import javax.sound.midi.MidiSystem;
import javax.sound.midi.ShortMessage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.roach.margia.model.Chord;

class MidiFileRecorderTest {
	@TempDir
	Path tempDir;

	@Test
	void transportStartsAndStopsTheArmedRecording() throws Exception {
		var transport = Transport.instance();
		transport.stop();
		transport.reset();
		Path midiFile = tempDir.resolve("transport-recording.mid");

		transport.startRecording(midiFile);
		assertTrue(Files.notExists(midiFile), "arming while stopped must not create the MIDI file");

		transport.start();
		assertTrue(Files.exists(midiFile), "starting playback should open the MIDI file");

		transport.stop();
		assertEquals(1, MidiSystem.getSequence(midiFile.toFile()).getTracks().length);
		transport.reset();
	}

	@Test
	void writesEventsToFileAsTheyAreRecordedAndFinalizesValidMidi() throws Exception {
		var recorder = new MidiFileRecorder();
		Path midiFile = tempDir.resolve("recording.mid");
		recorder.start(midiFile, 120);
		long headerAndTempoSize = Files.size(midiFile);

		recorder.recordChord("test-device", 2, new Chord(Set.of(60), 3, 70), 10, 0);
		long afterChordSize = Files.size(midiFile);
		assertTrue(afterChordSize > headerAndTempoSize, "channel events should be written immediately");

		recorder.recordControlChange(2, 1, 64);
		for (int pulse = 0; pulse < 18; pulse++) {
			recorder.advanceClockPulse();
		}
		recorder.stop();

		var sequence = MidiSystem.getSequence(midiFile.toFile());
		assertEquals(24, sequence.getResolution());
		assertEquals(1, sequence.getTracks().length);
		var track = sequence.getTracks()[0];
		boolean hasTempo = false;
		int programChanges = 0;
		int noteOns = 0;
		long noteOffTick = -1;
		int controlChanges = 0;
		for (int i = 0; i < track.size(); i++) {
			var event = track.get(i);
			if (event.getMessage() instanceof javax.sound.midi.MetaMessage meta && meta.getType() == 0x51) {
				hasTempo = true;
			}
			if (event.getMessage() instanceof ShortMessage message) {
				switch (message.getCommand()) {
				case ShortMessage.PROGRAM_CHANGE -> programChanges++;
				case ShortMessage.NOTE_ON -> noteOns++;
				case ShortMessage.NOTE_OFF -> noteOffTick = event.getTick();
				case ShortMessage.CONTROL_CHANGE -> controlChanges++;
				default -> { /* do nothing */ }
				}
			}
		}

		assertTrue(hasTempo);
		assertEquals(1, programChanges);
		assertEquals(1, noteOns);
		assertEquals(18, noteOffTick);
		assertEquals(1, controlChanges);
	}
}
