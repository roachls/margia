package org.roach.margia.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.roach.margia.view.Memento;

class CommandCaretakerTest {

	@AfterEach
	void clearHistory() {
		CommandCaretaker.clear();
	}

	@Test
	void undoAndRedoPreserveCommandOrder() {
		int[] value = { 0 };
		recordChange(value);
		value[0]++;
		recordChange(value);
		value[0]++;

		CommandCaretaker.undo();
		CommandCaretaker.undo();
		assertEquals(0, value[0]);

		CommandCaretaker.redo();
		assertEquals(1, value[0]);
		CommandCaretaker.redo();
		assertEquals(2, value[0]);

		CommandCaretaker.undo();
		assertEquals(1, value[0]);
	}

	@Test
	void newCommandClearsRedoHistory() {
		int[] value = { 0 };
		recordChange(value);
		value[0]++;
		CommandCaretaker.undo();
		assertEquals(0, value[0]);

		recordChange(value);
		value[0] += 10;
		CommandCaretaker.redo();
		assertEquals(10, value[0]);
	}

	private static void recordChange(int[] value) {
		CommandCaretaker.pushStack(new Memento(_ -> value[0]++, List.of(_ -> value[0]--)));
	}
}
