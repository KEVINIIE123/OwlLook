package owllook;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import owllook.config.OwlLookConfig;

/**
 * Decides where the camera is while freelooking. The key is read once per tick; the mixins ask for
 * the camera's angles and distance once per frame.
 */
public final class FreelookController {
	/** Vanilla's third-person distance. Its request is this times the player's (or mount's) scale. */
	private static final float VANILLA_DISTANCE = 4.0f;
	/** Closer than this, a camera that started in first person is still inside the player's head. */
	private static final float INSIDE_HEAD_DISTANCE = 0.7f;
	/** Degrees per unit of mouse movement, the same as {@link Entity#turn}. */
	private static final float TURN_SPEED = 0.15f;
	/** Each notch of the wheel multiplies or divides the distance by this, so it feels the same near and far. */
	private static final double SCROLL_STEP = 1.15;
	/** The camera covers about two thirds of the remaining way to the scrolled distance in this time. */
	private static final double SCROLL_GLIDE_NANOS = 50_000_000.0;

	private enum State {
		/** Vanilla is in control. */
		IDLE,
		/** The mouse turns the camera instead of the player. */
		ACTIVE,
		/** The key was let go and the camera is gliding back. The mouse turns the player again. */
		RETURNING
	}

	@FunctionalInterface
	public interface WallCheck {
		/** Shortens the distance so that the camera stays in front of any block behind it. */
		float limit(float distance);
	}

	private final OwlLookConfig config;
	/** 0 is the view freelook started from, 1 is fully zoomed out. */
	private final Transition zoom = new Transition();

	private State state = State.IDLE;
	private LocalPlayer player;
	private CameraType originalView = CameraType.FIRST_PERSON;
	private boolean keyWasDown;

	/** The camera's angles: set by the mouse while active, and by {@link #updateAngles} on the way back. */
	private float yaw;
	private float pitch;

	/** How far the camera was turned away, and how far zoomed out, at the moment the key was let go. */
	private float releasedYawOffset;
	private float releasedPitchOffset;
	private float releasedZoom;

	private long frameTime;
	private float scaledDistance;

	/** What scrolling multiplies the zoom distance by: where the camera is headed, and where it is by now. */
	private float scrollTarget = 1.0f;
	private float scroll = 1.0f;
	private boolean stoppedByWall;
	/** The value of {@link #scroll} that would put the camera exactly at the wall that stops it. */
	private float scrollAtWall;

	public FreelookController(OwlLookConfig config) {
		this.config = config;
	}

	public void tick(Minecraft client, KeyMapping key) {
		boolean pressed = wasJustPressed(key);

		if (state != State.IDLE && (client.player != player || !canFreelook(client))) {
			stopImmediately(client.options);
		}

		if (!canFreelook(client)) {
			return;
		}

		if (state != State.IDLE && client.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			// The view was switched with F5: keep what was picked instead of restoring the old one.
			state = State.IDLE;
			return;
		}

		boolean wanted = switch (config.keyMode) {
			// Needing a fresh press keeps a key that is still held from undoing an F5 press right away.
			case HOLD -> key.isDown() && (pressed || state == State.ACTIVE);
			case TOGGLE -> pressed != (state == State.ACTIVE);
		};
		long now = System.nanoTime();

		if (wanted && state != State.ACTIVE) {
			start(client, now);
		} else if (!wanted && state == State.ACTIVE) {
			release(now);
		}

		if (state == State.RETURNING && zoom.isDoneAt(now)) {
			stopImmediately(client.options);
		}
	}

	/**
	 * True once per press. Holding a key down produces repeated clicks, which would make toggle mode
	 * flicker, so clicks only count when the key wasn't already down.
	 */
	private boolean wasJustPressed(KeyMapping key) {
		boolean clicked = false;

		while (key.consumeClick()) {
			clicked = true;
		}

		boolean down = key.isDown();
		boolean pressed = (clicked || down) && !keyWasDown;
		keyWasDown = down;
		return pressed;
	}

	private static boolean canFreelook(Minecraft client) {
		return client.player != null && client.player.isAlive() && client.getCameraEntity() == client.player;
	}

	private void start(Minecraft client, long now) {
		// When the camera is still on its way back, it simply turns around from where it is.
		if (state == State.IDLE) {
			player = client.player;
			originalView = client.options.getCameraType();
			yaw = originalYaw(player.getViewYRot(1.0f));
			pitch = originalPitch(player.getViewXRot(1.0f));
			zoom.jumpTo(0.0f);
			scaledDistance = 0.0f;
			scrollTarget = 1.0f;
			scroll = 1.0f;
			stoppedByWall = false;
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}

		state = State.ACTIVE;
		zoom.animateTo(1.0f, config.zoomOutMillis, now);
	}

	private void release(long now) {
		state = State.RETURNING;
		releasedYawOffset = Mth.wrapDegrees(yaw - originalYaw(player.getViewYRot(1.0f)));
		releasedPitchOffset = pitch - originalPitch(player.getViewXRot(1.0f));
		releasedZoom = zoom.valueAt(now);
		zoom.animateTo(0.0f, config.zoomInMillis, now);
	}

	private void stopImmediately(Options options) {
		state = State.IDLE;
		player = null;
		options.setCameraType(originalView);
	}

	/** Turns the camera instead of the player. Returns whether the movement was used up. */
	public boolean turnCamera(Entity entity, double mouseX, double mouseY) {
		if (state != State.ACTIVE || entity != player) {
			return false;
		}

		yaw += (float) mouseX * TURN_SPEED;
		pitch = Math.clamp(pitch + (float) mouseY * TURN_SPEED, -90.0f, 90.0f);
		return true;
	}

	/** Moves the camera closer (positive) or further away. Returns whether the movement was used up. */
	public boolean scrollCamera(double notches) {
		if (state != State.ACTIVE || !config.scrollToZoom) {
			return false;
		}

		if (stoppedByWall) {
			if (notches <= 0) {
				// Otherwise the camera would shoot off as soon as the wall is gone.
				return true;
			}

			// Start from what the player sees, not from the distance behind the wall.
			scroll = scrollAtWall;
			scrollTarget = scrollAtWall;
		}

		scrollTarget = Math.clamp((float) (scrollTarget * Math.pow(SCROLL_STEP, -notches)),
				OwlLookConfig.MIN_DISTANCE / config.zoomDistance, OwlLookConfig.MAX_DISTANCE / config.zoomDistance);
		return true;
	}

	private void followWheel(long elapsedNanos) {
		if (!config.scrollToZoom) {
			scrollTarget = 1.0f;
		}

		int animationMillis = scrollTarget > scroll ? config.zoomOutMillis : config.zoomInMillis;
		double covered = animationMillis == 0 ? 1.0 : 1.0 - Math.exp(-elapsedNanos / SCROLL_GLIDE_NANOS);
		scroll += (float) ((scrollTarget - scroll) * covered);
	}

	/**
	 * Called at the start of every camera update with the angles vanilla would use.
	 *
	 * @return whether {@link #yaw()} and {@link #pitch()} should be used instead
	 */
	public boolean updateAngles(Options options, Entity cameraEntity, float vanillaYaw, float vanillaPitch) {
		if (state == State.IDLE || cameraEntity != player) {
			return false;
		}

		long now = System.nanoTime();
		followWheel(now - frameTime);
		frameTime = now;

		if (state == State.RETURNING) {
			if (zoom.isDoneAt(frameTime)) {
				stopImmediately(options);
				return false;
			}

			// Shrinking the offset instead of aiming at a fixed angle keeps the glide smooth even if the
			// player is already turning again.
			float remaining = zoom.valueAt(frameTime) / releasedZoom;
			yaw = originalYaw(vanillaYaw) + releasedYawOffset * remaining;
			pitch = Math.clamp(originalPitch(vanillaPitch) + releasedPitchOffset * remaining, -90.0f, 90.0f);
		}

		return true;
	}

	/** The front view looks back at the player. */
	private float originalYaw(float playerYaw) {
		return originalView.isMirrored() ? playerYaw + 180.0f : playerYaw;
	}

	private float originalPitch(float playerPitch) {
		return originalView.isMirrored() ? -playerPitch : playerPitch;
	}

	public float yaw() {
		return yaw;
	}

	public float pitch() {
		return pitch;
	}

	/** How far behind the player the camera should be, for any third-person view. */
	public float cameraDistance(float vanillaDistance, WallCheck walls) {
		if (state == State.IDLE) {
			return config.applyToF5 ? configuredDistance(vanillaDistance, walls) : walls.limit(vanillaDistance);
		}

		float near = 0.0f;

		if (!originalView.isFirstPerson()) {
			near = config.applyToF5 ? configuredDistance(vanillaDistance, walls) : walls.limit(vanillaDistance);
		}

		float far = freelookDistance(vanillaDistance, walls);
		float distance = Mth.lerp(zoom.valueAt(frameTime), near, far);
		scaledDistance = distance * VANILLA_DISTANCE / vanillaDistance;
		return distance;
	}

	private float freelookDistance(float vanillaDistance, WallCheck walls) {
		float blocks = Math.clamp(config.zoomDistance * scroll, OwlLookConfig.MIN_DISTANCE, OwlLookConfig.MAX_DISTANCE);
		float wanted = vanillaDistance * blocks / VANILLA_DISTANCE;
		float possible = config.cameraCollisions ? walls.limit(wanted) : wanted;
		stoppedByWall = possible < wanted * 0.99f;
		scrollAtWall = scroll * possible / wanted;
		return possible;
	}

	private float configuredDistance(float vanillaDistance, WallCheck walls) {
		// Scaling vanilla's request keeps its adjustments for player size and mounts.
		float distance = vanillaDistance * config.zoomDistance / VANILLA_DISTANCE;
		return config.cameraCollisions ? walls.limit(distance) : distance;
	}

	/** Whether the player's own model would fill the screen because the camera is inside its head. */
	public boolean isInsideHead() {
		return state != State.IDLE && originalView.isFirstPerson() && scaledDistance < INSIDE_HEAD_DISTANCE;
	}

	/** Whether the camera can currently end up inside blocks. */
	public boolean ignoresBlocks(Options options) {
		return !config.cameraCollisions
				&& (state != State.IDLE || config.applyToF5 && !options.getCameraType().isFirstPerson());
	}

	public boolean isActive() {
		return state == State.ACTIVE;
	}

	public boolean isIdle() {
		return state == State.IDLE;
	}
}
