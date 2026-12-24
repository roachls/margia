package org.roach.margia.controller.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.Musician;
import org.roach.margia.model.Chord;

class RandomRuleTest {
	@Test
	void zeroRestsDoesNotAddPausesBetweenChordStrings() {
		assertContinuousStrings(createMusicianWithOneChordPerString(0));
	}

	@Test
	void unsetRestOptionUsesZeroRestDefault() {
		var musician = Musician.newInstance();
		musician.getOptions().getRuleOptions().setRuleSpecificOption("maxChordStringLength", 1);
		musician.setRule(new RandomRule());
		assertContinuousStrings(musician);
	}

	@Test
	void missingNewOptionsKeepLegacyChordVelocityAndDuration() {
		var musician = Musician.newInstance();
		musician.setRule(new RandomRule());
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		long tick = playUntilFirstChord(musician, peer);
		Chord chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
		assertEquals(64, chord.velocity());
		assertEquals(1, chord.length());
	}

	@Test
	void fixedVelocityAndDurationAreAppliedToNewChords() {
		var musician = Musician.newInstance();
		musician.getOptions().getRuleOptions().setRuleSpecificOption("velocity", 92);
		musician.getOptions().getRuleOptions().setRuleSpecificOption("duration", 6);
		musician.setRule(new RandomRule());
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		playUntilFirstChord(musician, peer);
		Chord chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
		assertEquals(92, chord.velocity());
		assertEquals(6, chord.length());
	}

	@Test
	void randomizedVelocityAndDurationStayWithinConfiguredRanges() {
		var musician = Musician.newInstance();
		var options = musician.getOptions().getRuleOptions();
		options.setRuleSpecificOption("randomizeVelocity", true);
		options.setRuleSpecificOption("velocityMin", 30);
		options.setRuleSpecificOption("velocityMax", 90);
		options.setRuleSpecificOption("randomizeDuration", true);
		options.setRuleSpecificOption("durationMin", 3);
		options.setRuleSpecificOption("durationMax", 7);
		musician.setRule(new RandomRule());
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		long tick = 1;
		for (int i = 0; i < 50; i++) {
			while (peer.getQueueSize() == 0 && tick <= 1000) {
				musician.calculateAction(tick++);
				musician.doAction();
			}
			Chord chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
			assertTrue(chord.velocity() >= 30 && chord.velocity() <= 90);
			assertTrue(chord.length() >= 3 && chord.length() <= 7);
		}
	}

	@Test
	void oneConfiguredRestProducesExactlyOneRestTickBetweenStrings() {
		var musician = createMusicianWithOneChordPerString(1);
		var peer = Musician.newInstance();
		musician.addPeer(peer);

		long tick = playUntilFirstChord(musician, peer);
		int queueSize = peer.getQueueSize();
		musician.calculateAction(tick++);
		musician.doAction();
		assertEquals(queueSize, peer.getQueueSize(), "the configured rest tick should be silent");

		musician.calculateAction(tick);
		musician.doAction();
		assertEquals(queueSize + 1, peer.getQueueSize(), "playback should resume after exactly one rest tick");
	}

	@Test
	void chordStringLengthAndRestsAreIndependentOfChordDuration() {
		for (int duration = 1; duration <= 3; duration++) {
			var musician = Musician.newInstance();
			var options = musician.getOptions().getRuleOptions();
			options.setRuleSpecificOption("maxChordStringLength", 5);
			options.setRuleSpecificOption("restsBetweenChordStrings", 3);
			options.setRuleSpecificOption("duration", duration);
			musician.setRule(new RandomRule());
			var peer = Musician.newInstance();
			musician.addPeer(peer);

			long tick = playUntilFirstChord(musician, peer);
			Chord firstChord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
			assertEquals(duration, firstChord.length());

			for (int chordIndex = 1; chordIndex < 5; chordIndex++) {
				int elapsedTicks = 0;
				while (peer.getQueueSize() == 0 && elapsedTicks < duration) {
					musician.calculateAction(tick++);
					musician.doAction();
					elapsedTicks++;
				}
				assertEquals(duration, elapsedTicks,
						"each chord should play after its configured duration");
				Chord chord = assertInstanceOf(Chord.class, peer.getNextMessageReceived(false));
				assertEquals(duration, chord.length());
			}

			for (int unfinishedChordTick = 1; unfinishedChordTick < duration; unfinishedChordTick++) {
				musician.calculateAction(tick++);
				musician.doAction();
				assertEquals(0, peer.getQueueSize(), "rests must wait for the final chord to finish");
			}

			for (int rest = 0; rest < 3; rest++) {
				musician.calculateAction(tick++);
				musician.doAction();
				assertEquals(0, peer.getQueueSize(), "each configured rest tick should be silent");
			}

			musician.calculateAction(tick);
			musician.doAction();
			assertEquals(1, peer.getQueueSize(), "playback should resume after exactly three rest ticks");
		}
	}

	private static void assertContinuousStrings(Musician musician) {
		var peer = Musician.newInstance();
		musician.addPeer(peer);
		long tick = playUntilFirstChord(musician, peer);
		for (int i = 0; i < 5; i++) {
			int queueSize = peer.getQueueSize();
			musician.calculateAction(tick++);
			musician.doAction();
			assertEquals(queueSize + 1, peer.getQueueSize(), "each following tick should play the next chord");
		}
	}

	private static Musician createMusicianWithOneChordPerString(int restsBetweenChordStrings) {
		var musician = Musician.newInstance();
		musician.getOptions().getRuleOptions().setRuleSpecificOption("maxChordStringLength", 1);
		musician.getOptions().getRuleOptions().setRuleSpecificOption("restsBetweenChordStrings", restsBetweenChordStrings);
		musician.setRule(new RandomRule());
		return musician;
	}

	private static long playUntilFirstChord(Musician musician, Musician peer) {
		long tick = 1;
		while (peer.getQueueSize() == 0 && tick <= 100) {
			musician.calculateAction(tick++);
			musician.doAction();
		}
		assertTrue(peer.getQueueSize() > 0, "initial symmetry-breaking delay should eventually pass");
		return tick;
	}
}
