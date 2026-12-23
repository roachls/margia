package org.roach.margia.model;

import java.util.*;
import java.util.stream.Collectors;

import org.roach.margia.storage.Options;

/**
 * Represents a musical key along with a range of allowed notes
 */
@SuppressWarnings({ "javadoc", "java:S2386" })
public interface Key {
    RandomHolder randomHolder = new RandomHolder();

    static final List<Integer> MAJOR_INTERVALS = List.of(2, 2, 1, 2, 2, 2, 1);
    static final List<Integer> PENTATONIC_INTERVALS = List.of(2, 2, 3, 2, 3);
    static final List<Integer> CHROMATIC_INTERVALS = List.of(1);
    static final List<Integer> OCTATONIC_INTERVALS = List.of(1, 2);

    static final String MAJOR_INTERVAL_KEY = "MAJOR_INTERVALS";
    static final String PENTATONIC_KEY = "PENTATONIC_INTERVALS";
    static final String CHROMATIC_KEY = "CHROMATIC";
    static final String OCTOTONIC_KEY = "OCTOTONIC";

    // @formatter:off
    static final Map<String, List<Integer>> AVAILABLE_BASIS = Map.of(
            MAJOR_INTERVAL_KEY, MAJOR_INTERVALS,
            PENTATONIC_KEY, PENTATONIC_INTERVALS,
            CHROMATIC_KEY, CHROMATIC_INTERVALS,
            OCTOTONIC_KEY, OCTATONIC_INTERVALS
    );
    static final Map<List<Integer>, String> BASIS_MAP = Map.of(
            MAJOR_INTERVALS, MAJOR_INTERVAL_KEY,
            PENTATONIC_INTERVALS, PENTATONIC_KEY,
            CHROMATIC_INTERVALS, CHROMATIC_KEY,
            OCTATONIC_INTERVALS, OCTOTONIC_KEY
            );
    // @formatter:on

    static void initFromOptions() {
        randomHolder.setRandomSeed(Options.getInstance().getRandomSeed());
    }

    /**
     * @param intervals intervals making up the key
     * @param octaves   a list of octaves; need not be in order, and need not
     *                  include all intervening octaves. For example, including O2
     *                  and O6 will also include all notes from O3, O4, and O5.
     * @return a key
     */
    Key CMajor = generateKey("C Major", MAJOR_INTERVAL_KEY, 0);
    Key DbMajor = CMajor.transposeUp("Db Major", 1);
    Key DMajor = CMajor.transposeUp("D Major", 2);
    Key EbMajor = CMajor.transposeUp("Eb Major", 3);
    Key EMajor = CMajor.transposeUp("E Major", 4);
    Key FMajor = CMajor.transposeUp("F Major", 5);
    Key GbMajor = CMajor.transposeUp("Gb Major", 6);
    Key GMajor = CMajor.transposeUp("G Major", 7);
    Key AbMajor = CMajor.transposeUp("Ab Major", 8);
    Key AMajor = CMajor.transposeUp("A Major", 9);
    Key BbMajor = CMajor.transposeUp("Bb Major", 10);
    Key BMajor = CMajor.transposeUp("B Major", 11);

    Key CPentatonic = generateKey("C Pentatonic", PENTATONIC_KEY, 0);

    Key Chromatic = generateKey("Chromatic", CHROMATIC_KEY, 0);
    Key Octatonic = generateKey("Octatonic", OCTOTONIC_KEY, 0);

    static final Map<String, Key> BUILTIN_KEYS = List
            .of(CMajor, DbMajor, DMajor, EbMajor, EMajor, FMajor, GbMajor, GMajor, AbMajor, AMajor, BbMajor, BMajor,
                    CPentatonic, Chromatic, Octatonic)
            .stream().collect(Collectors.toMap(Key::getName, k -> k, (_, k2) -> k2, TreeMap::new));

    Map<String, Key> CUSTOM_KEYS = new TreeMap<>();

    List<Runnable> KEY_REGISTRY_LISTENERS = new ArrayList<>();

    static void addKeyRegistryListener(Runnable listener) {
        if (listener != null && !KEY_REGISTRY_LISTENERS.contains(listener)) {
            KEY_REGISTRY_LISTENERS.add(listener);
        }
    }

    static void removeKeyRegistryListener(Runnable listener) {
        KEY_REGISTRY_LISTENERS.remove(listener);
    }

    static void registerCustomKey(Key customKey) {
        CUSTOM_KEYS.put(customKey.getName(), customKey);
        List.copyOf(KEY_REGISTRY_LISTENERS).forEach(Runnable::run);
    }

    static void unregisterCustomKey(String keyName) {
        if (CUSTOM_KEYS.remove(keyName) != null) {
            List.copyOf(KEY_REGISTRY_LISTENERS).forEach(Runnable::run);
        }
    }

    static Key fromOptions(String keyName) {
        if (keyName == null || keyName.isBlank())
            return null;
        Key k = BUILTIN_KEYS.get(keyName);
        return k != null ? k : CUSTOM_KEYS.get(keyName);
    }

    static Map<String, Key> allKeys() {
        var all = new TreeMap<String, Key>(BUILTIN_KEYS);
        all.putAll(CUSTOM_KEYS);
        return Collections.unmodifiableMap(all);
    }

    static Key generateKey(final String name, final String basis, final int startingNote) {
        return generateKey(name, basis, AVAILABLE_BASIS.get(basis), startingNote);
    }

    /**
     * Generate a key using the specified intervals starting at the given start note
     * and ending with the note within the key that is less then or equal to the
     * range hi
     * 
     * @param intervals    intervals making up the key
     * @param startingNote start note
     * @param rangeHi      end range
     * @return a key
     */
    static Key generateKey(final String name, final String basis, final List<Integer> intervals,
            final int startingNote) {
        if (intervals == null || intervals.isEmpty()) {
            throw new IllegalArgumentException("Intervals list cannot be empty");
        }
        var n = startingNote;
        var intervalNum = 0;
        var list = new ArrayList<Integer>();
        while (n <= 127) {
            if (n >= 0) {
                list.add(n);
            }
            int step = intervals.get(intervalNum);
            if (step <= 0) {
                throw new IllegalArgumentException("Intervals must be positive integers");
            }
            n += step;
            intervalNum = (intervalNum + 1) % intervals.size();
        }
        final var immutableNotes = List.copyOf(list);
        return new Key() {
            @Override
            public List<Integer> notes() {
                return immutableNotes;
            }

            @Override
            public String getName() { return name; }

            @Override
            public String getBasis() { return basis; }
        };
    }

    List<Integer> notes();

    default int randomNote() {
        var noteNum = randomHolder.random.nextInt(notes().size());
        return notes().get(noteNum);
    }

    /**
     * Find the note the given number of indices up within the key; if it goes above
     * the top index, wrap around to the bottom
     * 
     * @param start    starting note
     * @param interval number of indices away
     * @return the note the given interval up
     */
    default int up(int start, int interval) {
        int nStart = start;
        var list = this.notes();
        int startIndex = list.indexOf(nStart);
        while (startIndex == -1) {
            nStart--;
            startIndex = list.indexOf(nStart);
        }
        int endIndex = (startIndex + interval - 1) % list.size();
        return list.get(endIndex);
    }

    /**
     * Find the note the given number of indices away within the key; if it goes
     * below 0, wrap around to the top
     * 
     * @param start    starting note
     * @param interval number of indices away
     * @return the note the given interval down
     */
    default int down(int start, int interval) {
        int nStart = start;
        var list = this.notes();
        int startIndex = list.indexOf(nStart);
        while (startIndex == -1) {
            nStart++;
            startIndex = list.indexOf(nStart);
        }
        int endIndex = (startIndex - (interval - 1));
        if (endIndex < 0)
            endIndex = list.size() - 1;
        endIndex %= list.size();
        return list.get(endIndex);
    }

    default int lowestNote() {
        return notes().get(0);
    }

    default int highestNote() {
        return notes().get(notes().size() - 1);
    }

    default Key transposeUp(String name, int interval) {
        return generateKey(name, this.getBasis(), interval);
    }

    default String getName() { return BASIS_MAP.getOrDefault(notes(), "null"); }

    /**
     * Takes a note that may or may not already be in this key, and adjusts it to
     * the closest in-key note.
     * 
     * @param note input note
     * @return the closest note from this key
     */
    default int adjustNoteToKey(int note) {
        return findNearest(notes(), note);
    }

    // uses binary-search to find the nearest note in O(log n) time
    private static int findNearest(List<Integer> sortedList, int target) {
        if (sortedList == null || sortedList.isEmpty()) {
            throw new NoSuchElementException("List cannot be null or empty");
        }

        int index = Collections.binarySearch(sortedList, target);

        // Exact match found
        if (index >= 0) {
            return sortedList.get(index);
        }

        // Convert negative result to the insertion point
        int insertionPoint = -(index + 1);

        // Target is smaller than all elements
        if (insertionPoint == 0) {
            return sortedList.get(0);
        }

        // Target is larger than all elements
        if (insertionPoint == sortedList.size()) {
            return sortedList.get(sortedList.size() - 1);
        }

        // Target falls between two elements; compare distances to both neighbors
        int left = sortedList.get(insertionPoint - 1);
        int right = sortedList.get(insertionPoint);

        // Use long to prevent integer overflow during subtraction
        long leftDiff = Math.abs((long) target - left);
        long rightDiff = Math.abs((long) right - target);

        // Returns the smaller number on a tie (<=); use (<) to favor the larger number
        return (leftDiff <= rightDiff) ? left : right;
    }

    String getBasis();

    static void reset() {
        randomHolder.reset();
    }
}
