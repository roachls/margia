package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.roach.margia.controller.rules.AbstractMusicianRule;
import org.roach.margia.model.MusicTimingModel;
import org.roach.margia.model.MusicianList;
import org.roach.margia.storage.Options;

class TransportIndependentMusiciansTest {
	@Test
	void independentModelRunsMusiciansConcurrentlyOnSeparateWorkers() {
		var transport = Transport.instance();
		var musicians = MusicianList.getInstance();
		var previousMusicians = new HashMap<>(musicians.getMusicians());
		var musicOptions = Options.getInstance().getMusicOptions();
		var previousModel = musicOptions.getTimingModel();
		var threadsByMusician = new ConcurrentHashMap<Integer, String>();
		var bothStarted = new CountDownLatch(2);

		previousMusicians.values().forEach(musicians::removeMusician);
		var first = Musician.newInstance();
		var second = Musician.newInstance();
		first.setRule(new ThreadRecordingRule(threadsByMusician, bothStarted));
		second.setRule(new ThreadRecordingRule(threadsByMusician, bothStarted));
		musicians.addMusician(first);
		musicians.addMusician(second);

		try {
			musicOptions.setTimingModel(MusicTimingModel.INDEPENDENT_MUSICIANS);
			transport.reset();
			transport.receiveClockPulse();

			assertEquals(2, threadsByMusician.size());
			assertNotEquals(threadsByMusician.get(first.getId()), threadsByMusician.get(second.getId()));
			assertTrue(threadsByMusician.values().stream().allMatch(name -> name.startsWith("Musician-")));
		} finally {
			musicOptions.setTimingModel(previousModel);
			transport.close();
			musicians.removeMusician(first);
			musicians.removeMusician(second);
			previousMusicians.values().forEach(musicians::addMusician);
			transport.reset();
		}
	}

	private static class ThreadRecordingRule extends AbstractMusicianRule {
		private final Map<Integer, String> threadsByMusician;
		private final CountDownLatch bothStarted;

		ThreadRecordingRule(Map<Integer, String> threadsByMusician, CountDownLatch bothStarted) {
			this.threadsByMusician = threadsByMusician;
			this.bothStarted = bothStarted;
		}

		@Override
		public void calculateAction(long tick) {
			threadsByMusician.put(musician.getId(), Thread.currentThread().getName());
			bothStarted.countDown();
			try {
				if (!bothStarted.await(2, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Musicians did not run concurrently");
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("Musician worker was interrupted", e);
			}
		}

		@Override
		public String getName() {
			return "threadRecording";
		}

		@Override
		public void initActionsAfterMusicianAssigned() {
			// No initialization is needed for this test rule.
		}

		@Override
		public AbstractMusicianRule copy() {
			return new ThreadRecordingRule(threadsByMusician, bothStarted);
		}
	}
}
