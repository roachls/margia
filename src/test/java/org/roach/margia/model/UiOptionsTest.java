package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UiOptionsTest {

	@Test
	void rotationAxisOptionDefaultsOffAndCopies() {
		UiOptions options = new UiOptions();
		assertFalse(options.isShowRotationAxis());

		options.setShowRotationAxis(true);
		UiOptions copy = new UiOptions();
		copy.copyFrom(options);

		assertTrue(copy.isShowRotationAxis());
		assertEquals(options, copy);
		assertEquals(options.hashCode(), copy.hashCode());

		copy.setShowRotationAxis(false);
		assertFalse(options.equals(copy));
	}
}
