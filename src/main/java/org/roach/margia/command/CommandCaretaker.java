package org.roach.margia.command;

import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.roach.margia.view.Memento;

/**
 * Stores commands in order to undo/redo them
 */
public class CommandCaretaker {
    private static final Deque<Memento> UNDO_STACK = new ConcurrentLinkedDeque<>();
    private static final Deque<Memento> REDO_STACK = new ConcurrentLinkedDeque<>();

    private CommandCaretaker() {
        // static methods only
    }

    /**
     * @param memento the memento to push onto the stack
     */
    public static void pushStack(Memento memento) {
        UNDO_STACK.push(memento);
        REDO_STACK.clear();
    }

    /**
     * Clear the undo and redo stacks
     */
    public static void clear() {
        UNDO_STACK.clear();
        REDO_STACK.clear();
    }

    /**
     * Undo the most recently recorded command, if any
     */
    public static void undo() {
        var memento = UNDO_STACK.poll();
        if (memento == null) {
            return;
        }
        for (var command : memento.undoCommands()) {
            command.execute(true);
        }
        REDO_STACK.push(memento);
    }

    /**
     * Redo the most recently undone command, if any
     */
    public static void redo() {
        var memento = REDO_STACK.poll();
        if (memento == null) {
            return;
        }
        memento.redoCommand().execute(true);
        UNDO_STACK.push(memento);
    }
}
