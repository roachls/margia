package org.roach.margia.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;

class PlayChordIntervalTest {

	@Test
	void zeroSemitonesDownRepeatsTheReceivedChord() {
		assertTransposedChord((musician, chord) -> new PlayChordDownInterval(musician, chord, 0).perform(), 0);
	}

	@Test
	void oneSemitoneDownTransposesTheReceivedChordDownOneSemitone() {
		assertTransposedChord((musician, chord) -> new PlayChordDownInterval(musician, chord, 1).perform(), -1);
	}

	@Test
	void zeroSemitonesUpRepeatsTheReceivedChord() {
		assertTransposedChord((musician, chord) -> new PlayChordUpInterval(musician, chord, 0).perform(), 0);
	}

	@Test
	void oneSemitoneUpTransposesTheReceivedChordUpOneSemitone() {
		assertTransposedChord((musician, chord) -> new PlayChordUpInterval(musician, chord, 1).perform(), 1);
	}

	private static void assertTransposedChord(MusicalActionFactory actionFactory, int semitoneDelta) {
		var musician = Musician.newInstance();
		var peer = Musician.newInstance();
		musician.addPeer(peer);
		musician.calculateAction(1);

		var inputChord = new Chord(Set.of(60, 64, 67), 1, 80);
		actionFactory.perform(musician, inputChord);

		assertEquals(new Chord(Set.of(60 + semitoneDelta, 64 + semitoneDelta, 67 + semitoneDelta), 1, 80),
				peer.getNextMessageReceived(false));
	}

	@FunctionalInterface
	private interface MusicalActionFactory {
		void perform(Musician musician, Chord chord);
	}

}
