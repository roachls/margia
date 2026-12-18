package org.roach.margia.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.*;
import org.roach.margia.model.*;

class CustomKeyManagementTest {

    private Options opts;
    private String originalDefaultKey;

    @BeforeEach
    void setUp() {
        opts = Options.getInstance();
        originalDefaultKey = opts.getDefaultMusicianOptions().getKeyName();

        Key.CUSTOM_KEYS.clear();
        opts.getCustomKeys().clear();
        opts.getMusicians().clear();
    }

    @AfterEach
    void tearDown() {
        Key.CUSTOM_KEYS.clear();
        opts.getCustomKeys().clear();
        opts.getMusicians().clear();
        opts.getDefaultMusicianOptions().setKeyName(originalDefaultKey);
    }

    @Test
    void testUpdateCustomKeyInPlaceRecalculatesIntervalsAndNotifiesListeners() {
        var originalDef = new CustomKeyDefinition("My Scale", 60, List.of(2, 2, 3));
        opts.addCustomKey(originalDef);

        AtomicInteger listenerCalls = new AtomicInteger();
        Runnable listener = listenerCalls::incrementAndGet;
        Key.addKeyRegistryListener(listener);

        try {
            // Update starting note and intervals while keeping the same name
            var updatedDef = new CustomKeyDefinition("My Scale", 48, List.of(5));
            opts.updateCustomKey("My Scale", updatedDef);

            assertEquals(1, opts.getCustomKeys().size());
            assertEquals(updatedDef, opts.getCustomKeys().get(0));
            assertEquals(1, listenerCalls.get());
            assertTrue(opts.isDirty());

            Key updatedKey = Key.fromOptions("My Scale");
            assertNotNull(updatedKey);
            assertEquals(48, updatedKey.lowestNote());
            assertEquals(List.of(48, 53, 58, 63), updatedKey.notes().subList(0, 4));
        } finally {
            Key.removeKeyRegistryListener(listener);
        }
    }

    @Test
    void testUpdateCustomKeyRenamePropagatesToMusiciansAndDefaults() {
        var oldDef = new CustomKeyDefinition("Old Key", 60, List.of(3, 4));
        opts.addCustomKey(oldDef);

        var m0 = new MusicianOptions();
        m0.setId(0);
        m0.setKeyName("Old Key");
        opts.getMusicians().put(0, m0);

        var m1 = new MusicianOptions();
        m1.setId(1);
        m1.setKeyName("C Major");
        opts.getMusicians().put(1, m1);

        opts.getDefaultMusicianOptions().setKeyName("Old Key");

        // Rename "Old Key" -> "New Key" with updated intervals
        var renamedDef = new CustomKeyDefinition("New Key", 62, List.of(2, 5));
        opts.updateCustomKey("Old Key", renamedDef);

        // Verify old key is gone and new key is registered
        assertNull(Key.fromOptions("Old Key"));
        assertNotNull(Key.fromOptions("New Key"));
        assertEquals(62, Key.fromOptions("New Key").lowestNote());
        assertEquals(1, opts.getCustomKeys().size());
        assertEquals("New Key", opts.getCustomKeys().get(0).name());

        // Verify musician and default references updated while unrelated musicians
        // stayed untouched
        assertEquals("New Key", m0.getKeyName());
        assertEquals("C Major", m1.getKeyName());
        assertEquals("New Key", opts.getDefaultMusicianOptions().getKeyName());
        assertTrue(opts.isDirty());
    }

    @Test
    void testRemoveCustomKeyClearsAssignedMusiciansAndDefaults() {
        var def = new CustomKeyDefinition("Temp Key", 60, List.of(4));
        opts.addCustomKey(def);

        var m0 = new MusicianOptions();
        m0.setId(0);
        m0.setKeyName("Temp Key");
        opts.getMusicians().put(0, m0);

        var m1 = new MusicianOptions();
        m1.setId(1);
        m1.setKeyName("C Major");
        opts.getMusicians().put(1, m1);

        opts.getDefaultMusicianOptions().setKeyName("Temp Key");

        AtomicInteger listenerCalls = new AtomicInteger();
        Runnable listener = listenerCalls::incrementAndGet;
        Key.addKeyRegistryListener(listener);

        try {
            opts.removeCustomKey("Temp Key");

            assertTrue(opts.getCustomKeys().isEmpty());
            assertNull(Key.fromOptions("Temp Key"));
            assertEquals("", m0.getKeyName());
            assertEquals("C Major", m1.getKeyName());
            assertEquals("", opts.getDefaultMusicianOptions().getKeyName());
            assertEquals(1, listenerCalls.get());
            assertTrue(opts.isDirty());
        } finally {
            Key.removeKeyRegistryListener(listener);
        }
    }

    @Test
    void testRemoveNonExistentCustomKeyIsNoOp() {
        opts.removeCustomKey("Does Not Exist");

        assertTrue(opts.getCustomKeys().isEmpty());
        assertNull(Key.fromOptions("Does Not Exist"));
    }
}
