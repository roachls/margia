package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.Key;

/**
 * Tell the musician to change to the given key
 * 
 * @param musician
 * @param key
 */
public record ChangeKeyAction(Musician musician, String key) implements MusicalAction {

    @Override
    public void perform() {
        if (Key.allKeys().containsKey(key))
            musician.getOptions().setKeyName(key);
        else
            musician.getLogger().atDebug().setMessage("{} attempted to change keys to a key that didn't exist ({})")
                    .addArgument(musician.getId()).addArgument(key).log();
    }

}
