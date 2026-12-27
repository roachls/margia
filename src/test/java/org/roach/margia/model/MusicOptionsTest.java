package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

class MusicOptionsTest {
	private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory()).registerModule(new JavaFXMapperModule());

	@Test
	void timingModelDefaultsToTickDrivenForLegacyOptions() throws Exception {
		var options = yamlMapper.readValue("musicOptions:\n  tempo: 90\n", StoredOptions.class);

		assertEquals(MusicTimingModel.TICK_DRIVEN, options.getMusicOptions().getTimingModel());
	}

	@Test
	void timingModelIsPersistedAndCopied() throws Exception {
		var original = yamlMapper.readValue(
				"musicOptions:\n  timingModel: INDEPENDENT_MUSICIANS\n", StoredOptions.class);

		var yaml = yamlMapper.writeValueAsString(original);
		assertTrue(yaml.contains("INDEPENDENT_MUSICIANS"));

		var loaded = yamlMapper.readValue(yaml, StoredOptions.class);
		assertEquals(MusicTimingModel.INDEPENDENT_MUSICIANS, loaded.getMusicOptions().getTimingModel());

		var copied = new StoredOptions();
		copied.copyFrom(loaded);
		assertEquals(MusicTimingModel.INDEPENDENT_MUSICIANS, copied.getMusicOptions().getTimingModel());
	}
}
