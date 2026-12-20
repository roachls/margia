package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.MuteMessage;

/**
 * @param musician the musician to mute
 * @param passOn   If true, pass on the message to other peers to mute
 *                 themselves
 */
public record MuteMusician(Musician musician, boolean passOn) implements MusicalAction {

    @Override
    public void perform() {
        if (musician != null) {
            musician.getOptions().setMuted(true);
            if (passOn)
                musician.sendMessageToPeers(new MuteMessage());
        }
    }

}
