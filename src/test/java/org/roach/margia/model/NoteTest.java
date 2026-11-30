package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class NoteTest {

    @Test
    void testGetNoteName() {
        assertEquals("Rest", Note.getNoteName(Note.REST));
        assertEquals("C-2", Note.getNoteName(Note.C_N2));
        assertEquals("C#/D♭-2", Note.getNoteName(Note.CS_N2));
        assertEquals("B-1", Note.getNoteName(Note.B_N1));
        assertEquals("C 0", Note.getNoteName(Note.C0));
        assertEquals("C 3", Note.getNoteName(Note.C3));
        assertEquals("C#/D♭ 4", Note.getNoteName(Note.CS4));
        assertEquals("G 8", Note.getNoteName(Note.G8));
    }

    @Test
    void testAllNotesRoundTrip() {
        for (int note = 0; note <= 127; note++) {
            String name = Note.getNoteName(note);
            assertNotNull(name);
            assertEquals(note, Note.getNoteNumber(name), "Round-trip failed for note " + note + " (" + name + ")");
        }
    }

    @ParameterizedTest
    @CsvSource({ "C-2, 0", "C#-2, 1", "Db-2, 1", "D♭-2, 1", "Bb-1, 22", "B♭-1, 22", "C0, 24", "C 0, 24", "c3, 60",
            "C 3, 60", "C#3, 61", "Db3, 61", "c# 3, 61", "C#/D♭ 4, 73", "F# 4, 78", "Gb4, 78", "G8, 127", "g 8, 127" })
    void testGetNoteNumberValidInputs(String input, int expectedNote) {
        assertEquals(expectedNote, Note.getNoteNumber(input));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   ", "Rest", "REST", "H3", "C9", "A8", "G#8", "C-3", "60", "invalid" })
    void testGetNoteNumberInvalidAndRestInputs(String input) {
        assertEquals(Note.REST, Note.getNoteNumber(input));
    }

    @Test
    void testGetNoteNumberNull() {
        assertEquals(Note.REST, Note.getNoteNumber(null));
    }
}
