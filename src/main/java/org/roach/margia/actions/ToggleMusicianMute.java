package org.roach.margia.actions;

import org.roach.margia.controller.Musician;
import org.roach.margia.model.ToggleMuteMessage;

/**
 * Tells the musician to toggle its muting
 * 
 * @param musician the musician to toggle
 * @param passOn   if {@code true}, pass on the message to toggle muting to
 *                 peers
 */
public record ToggleMusicianMute(Musician musician, boolean passOn) implements MusicalAction {

    @Override
    public void perform() {
        if (musician != null) {
            musician.getOptions().setMuted(false);
            if (passOn)
                musician.sendMessageToPeers(new ToggleMuteMessage());
        }
    }

}
