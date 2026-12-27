package org.roach.margia.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.OptionalInt;

import org.junit.jupiter.api.Test;

class AgentPanelTabSelectionTest {
	@Test
	void selectsLowestIdWhenNoneAreSelected() {
		assertEquals(OptionalInt.of(3), AgentPanel.findNextMusicianId(List.of(9, 3, 5), List.of()));
	}

	@Test
	void selectsNextExistingIdAfterSingleSelection() {
		assertEquals(OptionalInt.of(8), AgentPanel.findNextMusicianId(List.of(2, 4, 8), List.of(4)));
	}

	@Test
	void selectsNextUnselectedIdAfterMultipleSelections() {
		assertEquals(OptionalInt.of(7), AgentPanel.findNextMusicianId(List.of(2, 4, 7, 9), List.of(2, 4)));
	}

	@Test
	void wrapsToLowestIdWhenHighestIdIsSelected() {
		assertEquals(OptionalInt.of(2), AgentPanel.findNextMusicianId(List.of(2, 4, 9), List.of(9)));
	}

	@Test
	void wrapsToLowestUnselectedIdWhenMultipleMusiciansIncludingHighestAreSelected() {
		assertEquals(OptionalInt.of(2), AgentPanel.findNextMusicianId(List.of(2, 4, 9), List.of(4, 9)));
	}

	@Test
	void hasNoNextIdWhenAllMusiciansAreSelected() {
		assertEquals(OptionalInt.empty(), AgentPanel.findNextMusicianId(List.of(2, 4, 9), List.of(2, 4, 9)));
	}

	@Test
	void hasNoNextIdWhenThereAreNoMusicians() {
		assertEquals(OptionalInt.empty(), AgentPanel.findNextMusicianId(List.of(), List.of()));
	}

	@Test
	void selectsHighestIdInReverseWhenNoneAreSelected() {
		assertEquals(OptionalInt.of(9), AgentPanel.findPreviousMusicianId(List.of(9, 3, 5), List.of()));
	}

	@Test
	void selectsPreviousExistingIdAfterSingleSelection() {
		assertEquals(OptionalInt.of(4), AgentPanel.findPreviousMusicianId(List.of(2, 4, 8), List.of(8)));
	}

	@Test
	void selectsPreviousUnselectedIdAfterMultipleSelections() {
		assertEquals(OptionalInt.of(4), AgentPanel.findPreviousMusicianId(List.of(2, 4, 7, 9), List.of(7, 9)));
	}

	@Test
	void wrapsToHighestIdWhenLowestIdIsSelected() {
		assertEquals(OptionalInt.of(9), AgentPanel.findPreviousMusicianId(List.of(2, 4, 9), List.of(2)));
	}

	@Test
	void hasNoPreviousIdWhenAllMusiciansAreSelected() {
		assertEquals(OptionalInt.empty(), AgentPanel.findPreviousMusicianId(List.of(2, 4, 9), List.of(2, 4, 9)));
	}
}
