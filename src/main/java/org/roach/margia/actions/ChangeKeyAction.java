package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.ChangeKeyMessage;
import org.roach.margia.model.Key;

/**
 * Tell the musician to change to the given key
 * 
 * @param musician the musician to change
 * @param key      the key to change to
 * @param passOn   {@code true} to pass on the message to other musicians
 */
public record ChangeKeyAction(Musician musician, String key, boolean passOn) implements MusicalAction {

    @Override
    public void perform() {
        if (Key.allKeys().containsKey(key)) {
            musician.getOptions().setKeyName(key);
            if (passOn) musician.sendMessageToPeers(new ChangeKeyMessage(key));
        } else
            musician.getLogger().atDebug().setMessage("{} attempted to change keys to a key that didn't exist ({})")
                    .addArgument(musician.getId()).addArgument(key).log();
    }

}
