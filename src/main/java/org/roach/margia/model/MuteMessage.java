package org.roach.margia.model;

import org.roach.margia.controller.Musician;

/**
 * A message that tells a {@link Musician} to mute itself
 */
public record MuteMessage() implements MusicianMessage {

}
