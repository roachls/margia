package org.roach.margia.model;

import org.roach.margia.controller.Musician;

/**
 * A message that tells a {@link Musician} to unmute itself
 */
public record UnmuteMessage() implements MusicianMessage {

}
