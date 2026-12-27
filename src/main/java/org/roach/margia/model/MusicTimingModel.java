package org.roach.margia.model;

/**
 * Controls how musician actions are dispatched by the shared transport clock.
 */
public enum MusicTimingModel {
	/**
	 * tick-driven mode (legacy)
	 */
	TICK_DRIVEN("Tick-driven"),
	/**
	 * shared clock, independent musicians (new)
	 */
	INDEPENDENT_MUSICIANS("Shared clock, independent musicians");

	private final String displayName;

	MusicTimingModel(String displayName) {
		this.displayName = displayName;
	}

	@Override
	public String toString() {
		return displayName;
	}
}
