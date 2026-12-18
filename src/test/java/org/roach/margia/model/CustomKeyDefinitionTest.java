package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.*;
import org.roach.margia.storage.Options;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

class CustomKeyDefinitionTest {
    private ObjectMapper yamlMapper;

    @BeforeEach
    void setUp() {
        yamlMapper = new ObjectMapper(new YAMLFactory());
        yamlMapper.registerModule(new JavaFXMapperModule());

        Key.CUSTOM_KEYS.clear();
        Options.getInstance().getCustomKeys().clear();
    }

    @AfterEach
    void tearDown() {
        Key.CUSTOM_KEYS.clear();
        Options.getInstance().getCustomKeys().clear();
    }

    @Test
    void testStoredOptionsYamlRoundTripWithCustomKeys() throws Exception {
        var allFourths = new CustomKeyDefinition("All Fourths", 0, List.of(5));
        var doubleHarmonic = new CustomKeyDefinition("Double Harmonic", 60, List.of(1, 3, 1, 2, 1, 3, 1));

        var original = new StoredOptions();
        original.setCustomKeys(List.of(allFourths, doubleHarmonic));

        String yaml = yamlMapper.writeValueAsString(original);
        assertTrue(yaml.contains("All Fourths"));
        assertTrue(yaml.contains("Double Harmonic"));

        StoredOptions deserialized = yamlMapper.readValue(yaml, StoredOptions.class);
        assertNotNull(deserialized);
        assertEquals(2, deserialized.getCustomKeys().size());
        assertEquals(allFourths, deserialized.getCustomKeys().get(0));
        assertEquals(doubleHarmonic, deserialized.getCustomKeys().get(1));

        var target = new StoredOptions();
        target.copyFrom(deserialized);
        assertEquals(List.of(allFourths, doubleHarmonic), target.getCustomKeys());
    }

    @Test
    void testOptionsStoreAndLoadSyncsCustomKeysAndMusicianKeyLookup() throws Exception {
        var customDef = new CustomKeyDefinition("Whole Tone C3", 60, List.of(2));
        Options opts = Options.getInstance();
        opts.addCustomKey(customDef);
        assertTrue(opts.isDirty());

        var musicianOpts = new MusicianOptions();
        musicianOpts.setId(1);
        musicianOpts.setKeyName("Whole Tone C3");
        opts.getMusicians().put(1, musicianOpts);

        var out = new ByteArrayOutputStream();
        opts.store(out);
        assertFalse(opts.isDirty());

        Key.CUSTOM_KEYS.clear();
        opts.getCustomKeys().clear();
        opts.getMusicians().clear();
        assertNull(Key.fromOptions("Whole Tone C3"));

        var in = new ByteArrayInputStream(out.toByteArray());
        opts.load(in);

        Key restoredKey = Key.fromOptions("Whole Tone C3");
        assertNotNull(restoredKey, "Custom key should be registered in Key.CUSTOM_KEYS upon load");
        assertEquals("Whole Tone C3", restoredKey.getName());
        assertEquals(60, restoredKey.lowestNote());
        assertEquals(List.of(60, 62, 64, 66, 68, 70, 72), restoredKey.notes().subList(0, 7));

        MusicianOptions restoredMusician = opts.getMusicians().get(1);
        assertNotNull(restoredMusician);
        assertEquals("Whole Tone C3", restoredMusician.getKeyName());
    }

    @Test
    void testLegacyYamlWithoutCustomKeysDeserializesSafely() throws Exception {
        String legacyYaml = """
                randomSeed: 42
                """;

        StoredOptions deserialized = yamlMapper.readValue(legacyYaml.getBytes(StandardCharsets.UTF_8),
                StoredOptions.class);

        assertNotNull(deserialized.getCustomKeys());
        assertTrue(deserialized.getCustomKeys().isEmpty());
    }
}
