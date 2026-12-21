package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.UnmuteMessage;

/**
 * @param musician the musician to unmute
 * @param passOn   if {@code true}, pass on the message to unmute to peers
 */
public record UnmuteMusician(Musician musician, boolean passOn) implements MusicalAction {

    @Override
    public void perform() {
        if (musician != null) {
            musician.getOptions().setMuted(false);
            if (passOn)
                musician.sendMessageToPeers(new UnmuteMessage());
        }
    }

}
