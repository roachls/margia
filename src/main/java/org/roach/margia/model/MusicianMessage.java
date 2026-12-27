package org.roach.margia.model;

/**
 * A message that can be passed to a musician. Live note events use {@link ChordOn} and
 * {@link ChordOff}; a completed pair is adapted to a duration-bearing {@link Chord}
 * for existing musician rules.
 */
public sealed interface MusicianMessage permits ChangeKeyMessage, Chord, ChordOn, ChordOff, MuteMessage,
        ToggleMuteMessage, UnmuteMessage {
    // marker interface

}
