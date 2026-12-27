package org.roach.margia.view;

import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javafx.scene.image.Image;
import javafx.scene.image.ImageView;

@SuppressWarnings("javadoc")
public class Icons {
    private static final Logger LOGGER = LoggerFactory.getLogger(Icons.class);
    private static final int TOOLBAR_ICON_SIZE = 24;
    private static final int MENU_ICON_SIZE = 18;
    private static final Map<String, Image> LARGE_ICONS = new HashMap<>();
    private static final Map<String, Image> SMALL_ICONS = new HashMap<>();
    private static final Map<String, Image> HUGE_ICONS = new HashMap<>();
    public static final String ABOUT = "about";
    public static final String ADD = "add";
    public static final String ADD_CIRCLE = "add_circle";
    public static final String ADD_FAN = "fan";
    public static final String ADD_GRID = "add_grid";
    public static final String CONNECT = "connect";
    public static final String COPY = "copy";
    public static final String DELETE = "delete";
    public static final String DESELECT_ALL = "deselect_all";
    public static final String DISCONNECT = "disconnect";
    public static final String EXIT = "exit";
    public static final String HELP = "help";
    public static final String KEYBOARD = "keyboard";
    public static final String LISTENING = "listening";
    public static final String LOCK_ALL = "lock_all";
    public static final String LOCK = "lock";
    public static final String MOVE = "move";
    public static final String MUTE_ALL = "mute_all";
    public static final String MUTE = "mute";
    public static final String NOT_LISTENING = "not_listening";
    public static final String OPEN = "open";
    public static final String OPTIONS = "options";
    public static final String PASTE = "paste";
    public static final String PAUSE = "pause";
    public static final String RECORD = "record";
    public static final String REWIND = "rewind";
    public static final String SAVE = "save";
    public static final String SELECT = "select";
    public static final String SELECT_ALL = "select_all";
    public static final String SELECT_CONNECTED = "select_connected";
    public static final String START = "start";
    public static final String UNLOCK_ALL = "unlock_all";
    public static final String UNLOCK = "unlock";
    public static final String UNMUTE = "unmute";
    public static final String UNMUTE_ALL = "unmute_all";

    static {
        for (var key : new String[] { ABOUT, ADD, ADD_CIRCLE, ADD_GRID, CONNECT, COPY, DELETE, DISCONNECT, DESELECT_ALL,
                ADD_FAN, HELP, KEYBOARD, LISTENING, LOCK_ALL, LOCK, MOVE, MUTE_ALL, MUTE, NOT_LISTENING, OPEN, OPTIONS,
                PASTE, SAVE, SELECT_ALL, SELECT, SELECT_CONNECTED, UNLOCK, UNLOCK_ALL, UNMUTE, UNMUTE_ALL, EXIT }) {
            LARGE_ICONS.put(key, createImage(key, TOOLBAR_ICON_SIZE));
            SMALL_ICONS.put(key, createImage(key, MENU_ICON_SIZE));
        }
        for (var key : new String[] { PAUSE, START, RECORD, REWIND }) {
            HUGE_ICONS.put(key, createImage(key, 25));
        }
    }

    private Icons() {
        // no instantiation
    }

    public static ImageView getToolbarIcon(String name) {
        var img = SMALL_ICONS.get(name);
        return img != null ? new ImageView(img) : null;
    }

    public static ImageView getButtonIcon(String name) {
        var img = HUGE_ICONS.get(name);
        return img != null ? new ImageView(img) : null;
    }

    public static ImageView getMenuIcon(String name) {
        return getToolbarIcon(name);
    }

    private static Image createImage(String path, int scale) {
        try (var resource = Icons.class.getResourceAsStream(String.format("/icons/%s.png", path))) {
            if (resource == null) {
                LOGGER.atError().setMessage("Unable to find image resource {}").addArgument(path).log();
                return null;
            }
            return new Image(resource, scale, scale, true, true);
        } catch (java.io.IOException e) {
            LOGGER.atError().setCause(e).setMessage("Unable to load image file {}").addArgument(path).log();
            return null;
        }
    }

}
