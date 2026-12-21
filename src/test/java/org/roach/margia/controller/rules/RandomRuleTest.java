package org.roach.margia.controller.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.Musician;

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
