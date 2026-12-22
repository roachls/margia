package org.roach.margia.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TransportTest {

	@Test
	void resetReturnsTickToOne() {
		Transport transport = Transport.instance();
		transport.reset();

		assertEquals(1, transport.getTick());
	}
}
