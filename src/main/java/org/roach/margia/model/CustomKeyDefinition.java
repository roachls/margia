package org.roach.margia.model;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Jackson-serializable representation of a user-defined {@link Key}.
 * 
 * @param name         Name of the key
 * @param startingNote The base note upon which all intervals are calculated
 * @param intervals    the list of intervals to build the key
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CustomKeyDefinition(String name, int startingNote, List<Integer> intervals) {

    private static final String CUSTOM = "CUSTOM:";

    /**
     * Don't allow intervals to be null
     * 
     * @param name         Name of the key
     * @param startingNote The base note upon which all intervals are calculated
     * @param intervals    the list of intervals to build the key
     */
    public CustomKeyDefinition {
        intervals = intervals == null ? List.of() : List.copyOf(intervals);
    }

    /**
     * @return a new {@link Key} based on this definition
     */
    @JsonIgnore
    public Key toKey() {
        String basisString = intervals.stream().map(String::valueOf).collect(Collectors.joining(","));
        return Key.generateKey(name, CUSTOM + basisString, intervals, startingNote);
    }

    /**
     * @param key a {@link Key}
     * @return a new definition based on the given key
     */
    public static CustomKeyDefinition fromKey(Key key) {
        int start = key.notes().isEmpty() ? 0 : key.notes().get(0);
        String basis = key.getBasis();
        if (basis != null && basis.startsWith(CUSTOM)) {
            var parsedIntervals = Arrays.stream(basis.substring(CUSTOM.length()).split(",")).filter(s -> !s.isBlank())
                    .map(Integer::parseInt).toList();
            return new CustomKeyDefinition(key.getName(), start, parsedIntervals);
        }
        throw new IllegalArgumentException("Key is not a custom key: " + key.getName());
    }
}
