package org.roach.margia.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import javafx.geometry.Point3D;
import org.junit.jupiter.api.Test;

class UiOptionsTest {

	@Test
	void rotationAxisOptionDefaultsOffAndCopies() {
		UiOptions options = new UiOptions();
		assertFalse(options.isShowRotationAxis());

		options.setShowRotationAxis(true);
		UiOptions copy = new UiOptions();
		copy.copyFrom(options);

		assertTrue(copy.isShowRotationAxis());
		assertEquals(options, copy);
		assertEquals(options.hashCode(), copy.hashCode());

		copy.setShowRotationAxis(false);
		assertFalse(options.equals(copy));
	}

	@Test
	void cameraOptionsRoundTripThroughSaveFile() throws Exception {
		var options = new StoredOptions();
		var camera = new CameraOptions();
		camera.setPivotPosition(new Point3D(12.0, -34.0, 56.0));
		camera.setPitch(-42.0);
		camera.setYaw(123.0);
		camera.setZoom(-1400.0);
		options.getUiOptions().setCameraOptions(camera);

		var mapper = new ObjectMapper(new YAMLFactory());
		mapper.registerModule(new JavaFXMapperModule());
		StoredOptions loaded = mapper.readValue(mapper.writeValueAsBytes(options), StoredOptions.class);
		StoredOptions copied = new StoredOptions();
		copied.copyFrom(loaded);

		assertEquals(camera, loaded.getUiOptions().getCameraOptions());
		assertEquals(camera, copied.getUiOptions().getCameraOptions());
	}

	@Test
	void oldSaveFilesUseDefaultCameraOptions() throws Exception {
		var mapper = new ObjectMapper(new YAMLFactory());
		mapper.registerModule(new JavaFXMapperModule());
		StoredOptions loaded = mapper.readValue("uiOptions:\n  showNumbers: false\n", StoredOptions.class);

		assertEquals(new CameraOptions(), loaded.getUiOptions().getCameraOptions());
	}
}
