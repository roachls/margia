package org.roach.margia.model;

/**
 * A message that can be passed to a musician
 */
public sealed interface MusicianMessage permits ChangeKeyMessage, Chord, MuteMessage, ToggleMuteMessage, UnmuteMessage {
    // marker interface

}
