package owllook.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import owllook.config.OwlLookConfig.KeyMode;

class OwlLookConfigTest {
	@TempDir
	Path folder;
	Path file;

	@BeforeEach
	void setUp() {
		file = folder.resolve("config").resolve("owllook.json");
	}

	private OwlLookConfig loadFrom(String json) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, json);
		return OwlLookConfig.load(file);
	}

	private static void assertDefaults(OwlLookConfig config) {
		assertEquals(4.0f, config.zoomDistance);
		assertFalse(config.scrollToZoom);
		assertTrue(config.cameraCollisions);
		assertFalse(config.applyToF5);
		assertEquals(250, config.zoomOutMillis);
		assertEquals(200, config.zoomInMillis);
		assertEquals(KeyMode.HOLD, config.keyMode);
	}

	@Test
	void missingFileGivesDefaults() {
		assertDefaults(OwlLookConfig.load(file));
	}

	@Test
	void savesAndLoadsEverythingIntoANewFolder() {
		OwlLookConfig config = new OwlLookConfig();
		config.zoomDistance = 12.5f;
		config.scrollToZoom = true;
		config.cameraCollisions = false;
		config.applyToF5 = true;
		config.zoomOutMillis = 0;
		config.zoomInMillis = 850;
		config.keyMode = KeyMode.TOGGLE;
		config.save(file);

		OwlLookConfig loaded = OwlLookConfig.load(file);

		assertEquals(12.5f, loaded.zoomDistance);
		assertTrue(loaded.scrollToZoom);
		assertFalse(loaded.cameraCollisions);
		assertTrue(loaded.applyToF5);
		assertEquals(0, loaded.zoomOutMillis);
		assertEquals(850, loaded.zoomInMillis);
		assertEquals(KeyMode.TOGGLE, loaded.keyMode);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "not json", "{\"zoomDistance\":", "[]", "null", "{}", "{\"zoomDistance\": \"far\"}"})
	void unusableFilesGiveDefaults(String json) throws IOException {
		assertDefaults(loadFrom(json));
	}

	@Test
	void missingSettingsKeepTheirDefaults() throws IOException {
		OwlLookConfig config = loadFrom("{\"zoomDistance\": 9}");

		assertEquals(9.0f, config.zoomDistance);
		config.zoomDistance = 4.0f;
		assertDefaults(config);
	}

	@Test
	void outOfRangeValuesAreCorrected() throws IOException {
		OwlLookConfig big = loadFrom("{\"zoomDistance\": 900, \"zoomOutMillis\": 99999, \"zoomInMillis\": -5, \"keyMode\": \"SOMETIMES\"}");
		assertEquals(32.0f, big.zoomDistance);
		assertEquals(1000, big.zoomOutMillis);
		assertEquals(0, big.zoomInMillis);
		assertEquals(KeyMode.HOLD, big.keyMode);

		assertEquals(1.0f, loadFrom("{\"zoomDistance\": -3}").zoomDistance);
		assertEquals(4.0f, loadFrom("{\"zoomDistance\": NaN}").zoomDistance);
	}

	@Test
	void resetRestoresDefaults() throws IOException {
		OwlLookConfig config = loadFrom("{\"zoomDistance\": 20, \"scrollToZoom\": true, \"cameraCollisions\": false, \"applyToF5\": true, \"zoomOutMillis\": 0, \"zoomInMillis\": 0, \"keyMode\": \"TOGGLE\"}");
		config.reset();
		assertDefaults(config);
	}
}
