package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TransportTest {

	@Test
	void resetReturnsTickToZero() {
		Transport transport = Transport.instance();
		transport.reset();

		assertEquals(0, transport.getTick());
	}
}
