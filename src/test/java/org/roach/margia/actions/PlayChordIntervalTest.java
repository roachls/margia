package org.roach.margia.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;
import org.roach.margia.model.CustomKeyDefinition;
import org.roach.margia.model.Key;

class PlayChordIntervalTest {

	@Test
	void zeroScaleStepsDownRepeatsTheReceivedChord() {
		assertTransposedChord((musician, chord) -> new PlayChordDownInterval(musician, chord, 0).perform(),
				Set.of(60, 64, 67));
	}

	@Test
	void oneScaleStepDownKeepsNotesInTheMusiciansKey() {
		assertTransposedChord((musician, chord) -> new PlayChordDownInterval(musician, chord, 1).perform(),
				Set.of(55, 60, 64));
	}

	@Test
	void zeroScaleStepsUpRepeatsTheReceivedChord() {
		assertTransposedChord((musician, chord) -> new PlayChordUpInterval(musician, chord, 0).perform(),
				Set.of(60, 64, 67));
	}

	@Test
	void oneScaleStepUpKeepsNotesInTheMusiciansKey() {
		assertTransposedChord((musician, chord) -> new PlayChordUpInterval(musician, chord, 1).perform(),
				Set.of(64, 67, 72));
	}

	private static void assertTransposedChord(MusicalActionFactory actionFactory, Set<Integer> expectedNotes) {
		String keyName = "Interval Test C Triad";
		Key.registerCustomKey(new CustomKeyDefinition(keyName, 0, List.of(4, 3, 5)).toKey());
		try {
			var musician = Musician.newInstance();
			musician.getOptions().setKeyName(keyName);
			var peer = Musician.newInstance();
			musician.addPeer(peer);
			musician.calculateAction(1);

			var inputChord = new Chord(Set.of(60, 64, 67), 1, 80);
			actionFactory.perform(musician, inputChord);

			assertEquals(new Chord(expectedNotes, 1, 80), peer.getNextMessageReceived(false));
		} finally {
			Key.unregisterCustomKey(keyName);
		}
	}

	@FunctionalInterface
	private interface MusicalActionFactory {
		void perform(Musician musician, Chord chord);
	}

}
