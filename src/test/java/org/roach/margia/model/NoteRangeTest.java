package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class NoteRangeTest {
    final NoteRange start = new NoteRange(Octave.O3);

    @Test
    void testAdjustToRangeByOctaves() {
        var range = new NoteRange(Note.C2, Note.G4);
        assertEquals(Note.C2, range.adjustToRangeByOctaves(Note.C2));
        assertEquals(Note.C2, range.adjustToRangeByOctaves(Note.C1));
        assertEquals(Note.C2, range.adjustToRangeByOctaves(Note.C_N1));
        assertEquals(Note.A3, range.adjustToRangeByOctaves(Note.A3));
        assertEquals(Note.A3, range.adjustToRangeByOctaves(Note.A4));
        assertEquals(Note.REST, range.adjustToRangeByOctaves(Note.REST));
    }

    @Test
    void testAdjustToRangeNarrowSpanClamping() {
        // Range narrower than an octave (C3 to F3)
        var narrowRange = new NoteRange(Note.C3, Note.F3);
        assertEquals(Note.F3, narrowRange.adjustToRangeByOctaves(Note.G3));
        assertEquals(Note.C3, narrowRange.adjustToRangeByOctaves(Note.B2));
    }

    @Test
    void testNoteRangeIntInt() {
        NoteRange nr = new NoteRange(Note.C3, Note.AS3);
        assertEquals(Note.C3, nr.low());
        assertEquals(Note.AS3, nr.high());
        assertEquals(10, nr.span());
        assertDoesNotThrow(() -> new NoteRange(Note.C3, Note.C3));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(70, 60));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(-100, 60));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(0, 160));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(160, 160));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(100, 160));
        assertThrows(IllegalArgumentException.class, () -> new NoteRange(100, -160));
    }

    @Test
    void testNoteRangeOctave() {
        NoteRange nr = new NoteRange(Octave.O1);
        assertEquals(Note.C1, nr.low());
        assertEquals(Note.B1, nr.high());
        assertEquals(11, nr.span());
    }

    @Test
    void testNoteRangeOctaveOctave() {
        NoteRange nr = new NoteRange(Octave.O1, Octave.O3);
        assertEquals(Note.C1, nr.low());
        assertEquals(Note.B3, nr.high());
        assertEquals(35, nr.span());
    }

    @Test
    @SuppressWarnings("java:S5778")
    void testWithLow() {
        NoteRange adjusted = start.withLow(20);
        assertEquals(20, adjusted.low());
        assertEquals(start.high(), adjusted.high());
        assertEquals(start.span() + (start.low() - 20), adjusted.span());
        assertThrows(IllegalArgumentException.class, () -> start.withLow(start.high() + 1));
    }

    @Test
    void testSpan() {
        assertEquals(11, start.span());
    }

    @Test
    @SuppressWarnings("java:S5778")
    void testWithHigh() {
        NoteRange adjusted = start.withHigh(100);
        assertEquals(start.low(), adjusted.low());
        assertEquals(100, adjusted.high());
        assertEquals(start.span() + (100 - start.high()), adjusted.span());
        assertThrows(IllegalArgumentException.class, () -> start.withHigh(start.low() - 1));
    }

    @Test
    void testContains() {
        assertTrue(start.contains(Note.C3));
        assertTrue(start.contains(Note.E3));
        assertTrue(start.contains(Note.B3));
        assertFalse(start.contains(Note.B2));
        assertFalse(start.contains(Note.C4));
        assertFalse(start.contains(Note.REST));
    }

    @Test
    void testToString() {
        assertEquals("NoteRange[C 3 - B 3]", start.toString());
    }

    @Test
    void testCopy() {
        assertEquals(start, start.copy());
        assertNotSame(start, start.copy());
    }
}
