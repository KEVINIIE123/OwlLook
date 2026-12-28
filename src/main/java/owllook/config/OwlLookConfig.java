package owllook.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The settings, stored as JSON. Missing or impossible values fall back to something usable. */
public final class OwlLookConfig {
	public static final float MIN_DISTANCE = 1.0f;
	public static final float MAX_DISTANCE = 32.0f;
	public static final int MAX_ANIMATION_MILLIS = 1000;

	private static final Logger LOGGER = LoggerFactory.getLogger("OwlLook");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum KeyMode {
		HOLD,
		TOGGLE
	}

	/** In blocks. 4 is the vanilla third-person distance. */
	public float zoomDistance;
	/** Whether the mouse wheel moves the camera closer or further away while freelooking. */
	public boolean scrollToZoom;
	public boolean cameraCollisions;
	/** Whether distance and collisions also apply to the normal third-person view. */
	public boolean applyToF5;
	/** 0 turns the animation off. */
	public int zoomOutMillis;
	/** 0 turns the animation off. */
	public int zoomInMillis;
	public KeyMode keyMode;

	public OwlLookConfig() {
		reset();
	}

	public void reset() {
		zoomDistance = 4.0f;
		scrollToZoom = false;
		cameraCollisions = true;
		applyToF5 = false;
		zoomOutMillis = 250;
		zoomInMillis = 200;
		keyMode = KeyMode.HOLD;
	}

	public static OwlLookConfig load(Path file) {
		if (Files.exists(file)) {
			try {
				OwlLookConfig config = GSON.fromJson(Files.readString(file), OwlLookConfig.class);

				if (config != null) {
					config.fixInvalidValues();
					return config;
				}
			} catch (IOException | RuntimeException e) {
				// Depending on the mistake, Gson throws several kinds of runtime exception. A typo in the
				// file must never keep the game from starting.
				LOGGER.warn("Could not read {}, using the default settings", file, e);
			}
		}

		return new OwlLookConfig();
	}

	public void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, GSON.toJson(this));
		} catch (IOException e) {
			LOGGER.error("Could not save the settings to {}", file, e);
		}
	}

	private void fixInvalidValues() {
		OwlLookConfig defaults = new OwlLookConfig();

		if (!Float.isFinite(zoomDistance)) {
			zoomDistance = defaults.zoomDistance;
		}

		if (keyMode == null) {
			keyMode = defaults.keyMode;
		}

		zoomDistance = Math.clamp(zoomDistance, MIN_DISTANCE, MAX_DISTANCE);
		zoomOutMillis = Math.clamp(zoomOutMillis, 0, MAX_ANIMATION_MILLIS);
		zoomInMillis = Math.clamp(zoomInMillis, 0, MAX_ANIMATION_MILLIS);
	}
}
