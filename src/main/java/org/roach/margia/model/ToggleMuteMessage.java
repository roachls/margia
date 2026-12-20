package org.roach.margia.model;

import org.roach.margia.controller.Musician;

/**
 * A message that tells a {@link Musician} to toggle its muting status
 */
public record ToggleMuteMessage() implements MusicianMessage {

}
