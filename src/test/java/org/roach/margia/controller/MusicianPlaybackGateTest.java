package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.roach.margia.model.Chord;

class MusicianPlaybackGateTest {
	@Test
	void chordLengthTwoBlocksAnotherChordUntilTheThirdTick() {
		var musician = Musician.newInstance();
		var firstChord = new Chord(Set.of(60), 2, 64);
		var blockedChord = new Chord(Set.of(62), 16, 64);
		var nextChord = new Chord(Set.of(64), 1, 64);

		musician.calculateAction(1);
		musician.playChord(firstChord);
		assertEquals(1, musician.getChordsIvePlayed());

		musician.calculateAction(2);
		musician.playChord(blockedChord);
		assertEquals(1, musician.getChordsIvePlayed());
		assertEquals(firstChord, musician.getMyLastChord());

		musician.calculateAction(3);
		musician.playChord(nextChord);
		assertEquals(2, musician.getChordsIvePlayed());
		assertEquals(nextChord, musician.getMyLastChord());
	}

	@Test
	void mutedMusicianForwardsAcceptedChordToPeers() {
		var musician = Musician.newInstance();
		var peer = Musician.newInstance();
		var chord = new Chord(Set.of(60), 1, 64);
		musician.getOptions().setMuted(true);
		musician.addPeer(peer);

		musician.calculateAction(1);
		musician.playChord(chord);

		assertEquals(1, peer.getQueueSize());
		assertEquals(chord, musician.getMyLastChord());
		assertEquals(1, musician.getChordsIvePlayed());
	}
}
