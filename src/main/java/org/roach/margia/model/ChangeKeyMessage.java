package org.roach.margia.model;

import org.roach.margia.controller.Musician;

/**
 * A message to tell a {@link Musician} to change keys
 * 
 * @param keyName name of key to change to
 */
public record ChangeKeyMessage(String keyName) implements MusicianMessage {

}
