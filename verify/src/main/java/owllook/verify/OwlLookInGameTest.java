package owllook.verify;

import com.mojang.blaze3d.platform.InputConstants;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.phys.Vec3;
import owllook.OwlLook;
import owllook.config.OwlLookConfig;
import owllook.config.OwlLookConfig.KeyMode;
import owllook.config.OwlLookScreen;

/** Plays through OwlLook's features with real key presses and mouse movement, and measures the camera. */
public final class OwlLookInGameTest implements FabricClientGameTest {
	private static final double EXACT = 0.02;

	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext context;
	private TestInput input;
	private TestSingleplayerContext world;
	private int checks;

	private record View(double distance, float yaw, float pitch, float playerYaw, float playerPitch, CameraType type,
			Vec3 player) {
	}

	private record Sample(long millis, View view) {
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		this.input = context.getInput();

		// The suite is split in two so that both halves can run at the same time.
		switch (System.getProperty("owllook.verify.part")) {
			case "camera" -> cameraPart();
			case "controls" -> controlsPart();
			default -> throw new IllegalStateException("Unknown part");
		}

		System.out.println("OWLLOOK RESULT: " + checks + " checks, " + failures.size() + " failed");

		if (!failures.isEmpty()) {
			throw new AssertionError("Failed checks:\n" + String.join("\n", failures));
		}
	}

	private void cameraPart() {
		inWorld(state -> { }, () -> {
			section("animation", this::animation);
			section("mouse", this::mouseTurnsOnlyTheCamera);
			section("glide", this::releaseWhileStillMovingTheMouse);
			section("instant", this::animationsOff);
			section("distance", this::distances);
			section("scroll", this::scrolling);
			section("walls", this::walls);
			section("culling", this::worldStaysVisibleInsideStone);
		});
	}

	private void controlsPart() {
		defaultKey();
		modMenu();
		inWorld(state -> { }, () -> {
			section("f5", this::normalThirdPerson);
			section("f5 start", this::freelookFromThirdPerson);
			section("f5 during", this::switchingViewDuringFreelook);
			section("toggle", this::toggleMode);
			section("screen", this::settingsScreen);
			section("death", this::deathEndsFreelook);
			section("leave", () -> {
				OwlLook.CONFIG.keyMode = KeyMode.TOGGLE;
				tapFreelook();
				check("freelook is on when leaving the world", active());
			});
		});
		context.waitTicks(5);
		check("leaving the world restores first person",
				context.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.FIRST_PERSON);
		inWorld(OwlLookInGameTest::enableNewMinecarts, () -> section("minecart", this::newMinecarts));
	}

	private void inWorld(Consumer<WorldCreationUiState> settings, Runnable body) {
		try (TestSingleplayerContext singleplayer = context.worldBuilder().adjustSettings(settings).create()) {
			world = singleplayer;
			command("gamemode creative @a");
			command("fill -30 99 -40 30 99 40 minecraft:smooth_stone");
			body.run();
		}
	}

	// ---- The checks ----

	private void defaultKey() {
		InputConstants.Key key = context.computeOnClient(mc -> OwlLook.FREELOOK_KEY.getDefaultKey());
		// This constant is compiled per version here, so it is the real code of the running game.
		check("default key is Left Alt, code " + InputConstants.KEY_LALT, key.getValue() == InputConstants.KEY_LALT);
		check("default key is a keyboard key", key.getType() != InputConstants.Type.MOUSE);
		check("default key has a name: " + key.getDisplayName().getString(),
				!key.getDisplayName().getString().startsWith("key."));
		check("settings key is unbound", context.computeOnClient(mc -> OwlLook.SETTINGS_KEY.isUnbound()));
	}

	private void modMenu() {
		check("Mod Menu is installed", FabricLoader.getInstance().isModLoaded("modmenu"));
		check("Mod Menu opens OwlLook's settings", context.computeOnClient(mc -> {
			try {
				return Class.forName("com.terraformersmc.modmenu.ModMenu")
						.getMethod("getConfigScreen", String.class, Screen.class)
						.invoke(null, "owllook", mc.gui.screen()) instanceof OwlLookScreen;
			} catch (ReflectiveOperationException e) {
				e.printStackTrace();
				return false;
			}
		}));
	}

	private void animation() {
		OwlLook.CONFIG.zoomOutMillis = 1000;
		OwlLook.CONFIG.zoomInMillis = 600;
		check("starts in first person", view().type() == CameraType.FIRST_PERSON && view().distance() < EXACT);

		long pressed = System.nanoTime() / 1_000_000L;
		holdFreelook();
		context.waitTick();
		context.takeScreenshot("1-zoom-out-start");
		List<Sample> out = sampleFor(200);
		context.takeScreenshot("2-zoom-out-middle");
		out.addAll(sampleFor(1100));
		checkSteady("zoom-out", out, true);
		checkDuration("zoom-out", pressed, out, 4.0, 1000);
		check("ends 4 blocks away", near(view().distance(), 4.0));
		context.takeScreenshot("3-zoomed-out");

		long released = System.nanoTime() / 1_000_000L;
		releaseFreelook();
		List<Sample> in = sampleFor(900);
		checkSteady("zoom-in", in, false);
		checkDuration("zoom-in", released, in, 0.0, 600);
		check("back in first person", view().type() == CameraType.FIRST_PERSON && view().distance() < EXACT);
	}

	private void mouseTurnsOnlyTheCamera() {
		View before = view();
		holdFreelook();
		pause(400);
		moveMouse(400, 150);
		View turned = view();
		check("mouse turns the camera sideways: " + turned.yaw(), Math.abs(turned.yaw() - before.yaw()) > 20);
		check("mouse tilts the camera: " + turned.pitch(), turned.pitch() - before.pitch() > 5);
		check("player's yaw is untouched", turned.playerYaw() == before.playerYaw());
		check("player's pitch is untouched", turned.playerPitch() == before.playerPitch());
		check("distance stays the same", near(turned.distance(), 4.0));
		context.takeScreenshot("4-turned");

		moveMouse(0, 4000);
		check("looking down stops at 90", view().pitch() == 90.0f);
		moveMouse(0, -8000);
		check("looking up stops at -90", view().pitch() == -90.0f);

		input.holdKey(options -> options.keyUp);
		context.waitTicks(15);
		input.releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		Vec3 moved = view().player().subtract(before.player());
		check("walking follows the player, not the camera: " + moved, moved.z > 1 && Math.abs(moved.x) < 0.01);

		releaseFreelook();
		pause(500);
		View after = view();
		check("camera looks where the player looks again",
				near(after.yaw(), after.playerYaw()) && near(after.pitch(), after.playerPitch()));
		check("player still faces the same way", after.playerYaw() == before.playerYaw());
	}

	private void releaseWhileStillMovingTheMouse() {
		OwlLook.CONFIG.zoomInMillis = 800;
		holdFreelook();
		pause(400);
		// More than a full turn: the way back must be the short one.
		moveMouse(3600, 0);
		float offset = wrap(view().yaw() - view().playerYaw());
		releaseFreelook();
		float previous = Float.MAX_VALUE;
		boolean shrinking = true;

		for (long end = System.nanoTime() + 1_100_000_000L; System.nanoTime() < end; ) {
			input.moveCursor(4, 0);
			context.waitTick();
			View view = view();
			float away = Math.abs(view.yaw() - view.playerYaw());
			// The mouse moves the player between the camera update and this reading, hence the margin.
			shrinking &= away <= previous + 2.0f && away <= Math.abs(offset) + 2.0f;
			previous = away;
		}

		View end = view();
		check("camera glides back the short way (from " + offset + ")", shrinking);
		check("mouse turns the player again during the glide", Math.abs(end.playerYaw()) > 1);
		check("glide ends on the player's view", end.type() == CameraType.FIRST_PERSON && near(wrap(end.yaw() - end.playerYaw()), 0));

		// Changing your mind halfway must not make the camera jump.
		holdFreelook();
		pause(400);
		long released = System.nanoTime();
		releaseFreelook();
		pause(100);
		double returning = view().distance();
		holdFreelook();
		context.waitTick();
		double continued = view().distance();
		// Had the camera kept coming back all this time, it would be exactly this far away. Turning around
		// can only leave it further out, while starting over would put it at 0.
		double left = Math.max(0, 1 - (System.nanoTime() - released) / 800e6);
		double leastExpected = 4 * left * left * left;
		check(String.format(Locale.ROOT, "pressing again on the way back continues from there: %.2f, %.2f, at least %.2f",
				returning, continued, leastExpected),
				returning > 0.2 && returning < 3.9 && leastExpected > 0.1 && continued >= leastExpected - EXACT);
		pause(400);
		check("and zooms out fully", near(view().distance(), 4.0));
		releaseFreelook();
		pause(1000);
	}

	private void animationsOff() {
		OwlLook.CONFIG.zoomOutMillis = 0;
		OwlLook.CONFIG.zoomInMillis = 0;
		holdFreelook();
		context.waitTicks(2);
		check("without animation it is zoomed out at once", near(view().distance(), 4.0));
		releaseFreelook();
		context.waitTicks(2);
		check("without animation it is back at once",
				view().type() == CameraType.FIRST_PERSON && view().distance() < EXACT);
	}

	private void distances() {
		for (float distance : new float[] {1.0f, 2.5f, 10.0f, 32.0f}) {
			OwlLook.CONFIG.zoomDistance = distance;
			holdFreelook();
			pause(400);
			check("zoom distance " + distance + ": " + view().distance(), near(view().distance(), distance));

			if (distance == 10.0f) {
				context.takeScreenshot("5-distance-10");
			}

			releaseFreelook();
			pause(400);
		}
	}

	private void scrolling() {
		holdFreelook();
		pause(400);
		int slot = hotbarSlot();
		input.scroll(-1);
		pause(200);
		check("scroll off: the wheel switches the hotbar slot", hotbarSlot() != slot);
		check("scroll off: the camera stays put", near(view().distance(), 4.0));
		releaseFreelook();
		pause(300);

		OwlLook.CONFIG.scrollToZoom = true;
		slot = hotbarSlot();
		input.scroll(-1);
		context.waitTicks(2);
		check("scroll on: the wheel still switches slots without freelook", hotbarSlot() != slot);

		slot = hotbarSlot();
		holdFreelook();
		pause(400);
		input.scroll(-1);
		pause(500);
		check("scrolling down moves the camera away: " + view().distance(), near(view().distance(), 4.6));
		input.scroll(2);
		pause(500);
		check("scrolling up brings it closer: " + view().distance(), near(view().distance(), 4.0 / 1.15));

		input.scroll(-8);
		double previous = view().distance();
		boolean steady = true;
		int between = 0;

		for (Sample sample : sampleFor(500)) {
			double distance = sample.view().distance();
			steady &= distance >= previous - 1e-4;
			between += distance > 3.6 && distance < 10.4 ? 1 : 0;
			previous = distance;
		}

		check("the camera glides after the wheel, seen on the way " + between + " times", steady && between >= 1);
		input.scroll(-60);
		pause(600);
		check("scrolling out stops at 32 blocks: " + view().distance(), near(view().distance(), 32.0));
		input.scroll(60);
		pause(600);
		check("scrolling in stops at 1 block: " + view().distance(), near(view().distance(), 1.0));
		check("scrolling in freelook doesn't switch slots", hotbarSlot() == slot);
		check("scrolling doesn't change the setting", OwlLook.CONFIG.zoomDistance == 4.0f);
		releaseFreelook();
		pause(400);
		check("back in first person after scrolling",
				view().type() == CameraType.FIRST_PERSON && view().distance() < EXACT);

		// The wall's near side is 3.5 blocks behind the player.
		command("fill -6 100 -6 6 110 -4 minecraft:stone_bricks");
		holdFreelook();
		pause(400);
		double atWall = view().distance();
		check("the next freelook starts at the setting, up to the wall: " + atWall, atWall > 3.0 && atWall < 3.51);
		input.scroll(-5);
		pause(300);
		input.scroll(1);
		pause(500);
		check("one notch brings the camera off the wall: " + view().distance(), near(view().distance(), atWall / 1.15));
		input.scroll(-3);
		pause(500);
		input.scroll(-5);
		command("fill -6 100 -6 6 110 -4 minecraft:air");
		pause(400);
		check("scrolling against a wall isn't saved up: " + view().distance(), view().distance() < 4.7);

		OwlLook.CONFIG.zoomOutMillis = 0;
		OwlLook.CONFIG.zoomInMillis = 0;
		double before = view().distance();
		input.scroll(-2);
		context.waitTicks(2);
		check("without animations scrolling is instant", near(view().distance(), before * 1.15 * 1.15));
		OwlLook.CONFIG.scrollToZoom = false;
		context.waitTicks(2);
		check("turning the setting off goes back to the zoom distance", near(view().distance(), 4.0));
		releaseFreelook();
		context.waitTicks(3);
	}

	private void walls() {
		// The wall's near side is 3.5 blocks behind the player. Up to 26.3, vanilla's own wall check lets the
		// camera touch it (3.503), because it measures from the corners of the camera.
		command("fill -6 100 -6 6 110 -4 minecraft:stone_bricks");
		OwlLook.CONFIG.zoomDistance = 5.5f;
		holdFreelook();
		pause(400);
		double blocked = view().distance();
		check("collisions on: the wall stops the camera: " + blocked, blocked > 3.0 && blocked < 3.51);
		check("collisions on: normal culling", smartCull());

		OwlLook.CONFIG.cameraCollisions = false;
		context.waitTicks(2);
		check("collisions off: the camera is inside the wall", near(view().distance(), 5.5));
		check("collisions off: culling is off inside the wall", !smartCull());
		pause(300);
		double bright = brightPart(context.takeScreenshot("6-inside-wall"));
		check("collisions off: the view from inside the wall isn't blacked out: " + bright, bright > 0.8);

		OwlLook.CONFIG.zoomDistance = 12.0f;
		context.waitTicks(2);
		check("collisions off: the camera goes through the wall", near(view().distance(), 12.0));
		releaseFreelook();
		pause(400);
		check("first person has normal culling", smartCull());
		command("fill -6 100 -6 6 110 -4 minecraft:air");
	}

	/** A camera deep in solid stone, two chunk sections away from the cave the player is in. */
	private void worldStaysVisibleInsideStone() {
		command("tp @a 200.5 180 20.5 0 0");
		context.waitTicks(20);

		for (int z = -48; z < 48; z += 14) {
			for (int y : new int[] {96, 112, 128}) {
				world.getServer().runCommand("fill 176 " + y + " " + z + " 223 " + (y + 15) + " " + Math.min(z + 13, 47)
						+ " minecraft:stone");
			}
		}

		command("fill 198 120 18 202 123 24 minecraft:air");
		command("fill 198 119 18 202 119 24 minecraft:sea_lantern");
		command("tp @a 200.5 120 20.5 0 0");
		context.waitTicks(30);
		OwlLook.CONFIG.zoomDistance = 32.0f;
		OwlLook.CONFIG.cameraCollisions = false;
		holdFreelook();
		pause(1000);
		check("camera is deep inside the stone", near(view().distance(), 32.0));
		check("culling is off deep inside the stone", !smartCull());
		double bright = brightPart(context.takeScreenshot("7-deep-in-stone"));
		check("the view from deep inside the stone isn't blacked out: " + bright, bright > 0.01);
		releaseFreelook();
		pause(400);
	}

	private void normalThirdPerson() {
		OwlLook.CONFIG.zoomDistance = 10.0f;
		OwlLook.CONFIG.cameraCollisions = false;
		input.pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(3);
		check("F5 works as usual", view().type() == CameraType.THIRD_PERSON_BACK);
		check("F5 keeps the vanilla distance", near(view().distance(), 4.0));
		command("fill -6 100 -5 6 110 -2 minecraft:stone_bricks");
		check("F5 keeps the vanilla collisions: " + view().distance(), view().distance() < 1.51);
		check("F5 keeps the vanilla culling", smartCull());

		OwlLook.CONFIG.applyToF5 = true;
		context.waitTicks(2);
		check("applied to F5: distance and no collisions", near(view().distance(), 10.0));
		OwlLook.CONFIG.cameraCollisions = true;
		context.waitTicks(2);
		check("applied to F5: collisions", view().distance() < 1.51);
		command("fill -6 100 -5 6 110 -2 minecraft:air");
		View before = view();
		moveMouse(100, 0);
		check("F5 still turns the player", view().playerYaw() != before.playerYaw());
		setView(CameraType.FIRST_PERSON);
	}

	private void freelookFromThirdPerson() {
		for (CameraType type : new CameraType[] {CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT}) {
			OwlLook.CONFIG.zoomOutMillis = 1000;
			OwlLook.CONFIG.zoomInMillis = 300;
			OwlLook.CONFIG.zoomDistance = 8.0f;
			setView(type);
			context.waitTicks(3);
			View before = view();
			holdFreelook();
			context.waitTick();
			View started = view();
			check(type + ": starts from the same angle", Math.abs(wrap(started.yaw() - before.yaw())) < 0.1
					&& Math.abs(started.pitch() - before.pitch()) < 0.1);
			check(type + ": starts from the same distance: " + started.distance(),
					started.distance() >= before.distance() - EXACT && started.distance() < 6.5);
			pause(1200);
			check(type + ": reaches the zoom distance", near(view().distance(), 8.0));
			moveMouse(300, 50);
			releaseFreelook();
			pause(600);
			View after = view();
			check(type + ": the view is restored", after.type() == type && near(after.distance(), before.distance())
					&& Math.abs(wrap(after.yaw() - before.yaw())) < 0.1 && Math.abs(after.pitch() - before.pitch()) < 0.1);
		}

		setView(CameraType.FIRST_PERSON);
	}

	private void switchingViewDuringFreelook() {
		holdFreelook();
		pause(400);
		input.pressKey(options -> options.keyTogglePerspective);
		context.waitTicks(10);
		check("F5 during freelook ends it and keeps the picked view",
				!active() && view().type() == CameraType.THIRD_PERSON_FRONT);
		releaseFreelook();
		context.waitTicks(3);
		check("letting go of the key afterwards changes nothing", view().type() == CameraType.THIRD_PERSON_FRONT);
		setView(CameraType.FIRST_PERSON);
	}

	private void toggleMode() {
		OwlLook.CONFIG.keyMode = KeyMode.TOGGLE;
		tapFreelook();
		context.waitTicks(20);
		check("toggle: one press turns it on", active());
		tapFreelook();
		pause(500);
		check("toggle: another press turns it off", !active() && view().type() == CameraType.FIRST_PERSON);

		input.holdKey(InputConstants.KEY_LALT);
		boolean steady = true;

		for (int i = 0; i < 20; i++) {
			context.waitTick();
			// What the game does when the system repeats a key that is being held.
			context.runOnClient(mc -> KeyMapping.click(OwlLook.FREELOOK_KEY.getDefaultKey()));
			context.waitTick();
			steady &= active();
		}

		input.releaseKey(InputConstants.KEY_LALT);
		context.waitTicks(3);
		check("toggle: holding the key doesn't flicker", steady && active());
		tapFreelook();
		pause(500);
	}

	private void settingsScreen() {
		context.runOnClient(mc -> {
			OwlLook.SETTINGS_KEY.setKey(InputConstants.getKey("key.keyboard.k"));
			KeyMapping.resetMapping();
		});
		input.pressKey(InputConstants.KEY_K);
		context.waitTicks(3);
		check("the settings key opens the menu",
				context.computeOnClient(mc -> mc.gui.screen() instanceof OwlLookScreen));
		context.takeScreenshot("8-settings");

		clickWidget("Zoom Distance", 1.0);
		check("slider at the right end: " + label("Zoom Distance"),
				OwlLook.CONFIG.zoomDistance == 32.0f && label("Zoom Distance").equals("Zoom Distance: 32 blocks"));
		clickWidget("Zoom Distance", 0.0);
		check("slider at the left end: " + label("Zoom Distance"),
				OwlLook.CONFIG.zoomDistance == 1.0f && label("Zoom Distance").equals("Zoom Distance: 1 block"));
		clickWidget("Zoom Distance", 0.5);
		float middle = OwlLook.CONFIG.zoomDistance;
		check("slider in the middle: " + middle, middle >= 16 && middle <= 17 && middle * 2 == Math.round(middle * 2));

		for (int i = 0; i < 9; i++) {
			input.pressKey(InputConstants.KEY_RIGHT);
		}

		context.waitTick();
		check("arrow keys move the slider: " + OwlLook.CONFIG.zoomDistance, OwlLook.CONFIG.zoomDistance > middle);

		clickWidget("Zoom-Out Animation", 0.0);
		check("animation slider: " + label("Zoom-Out Animation"),
				OwlLook.CONFIG.zoomOutMillis == 0 && label("Zoom-Out Animation").endsWith("OFF"));
		clickWidget("Zoom-In Animation", 1.0);
		check("animation slider: " + label("Zoom-In Animation"),
				OwlLook.CONFIG.zoomInMillis == 1000 && label("Zoom-In Animation").endsWith("1000 ms"));

		OwlLook.CONFIG.scrollToZoom = false;
		OwlLook.CONFIG.cameraCollisions = true;
		OwlLook.CONFIG.applyToF5 = false;
		OwlLook.CONFIG.keyMode = KeyMode.HOLD;
		clickWidget("Scroll to Zoom", 0.5);
		clickWidget("Camera Collisions", 0.5);
		clickWidget("Also Apply to F5", 0.5);
		clickWidget("Freelook Key", 0.5);
		check("buttons change their settings", OwlLook.CONFIG.scrollToZoom && !OwlLook.CONFIG.cameraCollisions && OwlLook.CONFIG.applyToF5
				&& OwlLook.CONFIG.keyMode == KeyMode.TOGGLE);
		check("buttons update their text", label("Scroll to Zoom").endsWith("ON") && label("Camera Collisions").endsWith("OFF")
				&& label("Also Apply to F5").endsWith("ON") && label("Freelook Key").endsWith("Toggle"));

		float distance = OwlLook.CONFIG.zoomDistance;
		clickWidget("Done", 0.5);
		check("Done returns to the game", context.computeOnClient(mc -> mc.gui.screen() == null));
		OwlLookConfig saved = OwlLookConfig.load(OwlLook.CONFIG_FILE);
		check("the settings are saved", saved.zoomDistance == distance && saved.scrollToZoom && !saved.cameraCollisions && saved.applyToF5
				&& saved.zoomOutMillis == 0 && saved.zoomInMillis == 1000 && saved.keyMode == KeyMode.TOGGLE);

		input.pressKey(InputConstants.KEY_K);
		context.waitTicks(3);
		clickWidget("Reset", 0.5);
		check("Reset restores the defaults on screen: " + label("Zoom Distance"),
				label("Zoom Distance").equals("Zoom Distance: 4 blocks") && label("Camera Collisions").endsWith("ON")
						&& label("Freelook Key").endsWith("Hold"));
		input.pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check("Escape saves too", OwlLookConfig.load(OwlLook.CONFIG_FILE).zoomDistance == 4.0f);
	}

	private void deathEndsFreelook() {
		OwlLook.CONFIG.keyMode = KeyMode.TOGGLE;
		tapFreelook();
		check("freelook is on", active());
		command("kill @a");
		context.waitTicks(5);
		check("dying ends freelook", OwlLook.FREELOOK.isIdle() && view().type() == CameraType.FIRST_PERSON);
		context.runOnClient(mc -> mc.player.respawn());
		context.waitTicks(10);
		context.setScreen(() -> null);
		context.waitTicks(10);
	}

	private void newMinecarts() {
		command("fill -10 100 3 10 100 3 minecraft:rail");
		command("gamemode creative @a");
		command("summon minecraft:minecart 0.5 100 3.5");
		command("ride @p mount @e[type=minecraft:minecart,limit=1]");
		context.waitTicks(20);
		check("riding a minecart", context.computeOnClient(mc -> mc.player.isPassenger()));
		check("with the new minecart physics", context.computeOnClient(mc ->
				mc.player.getVehicle().level().enabledFeatures().contains(FeatureFlags.MINECART_IMPROVEMENTS)));
		View before = view();
		command("execute as @e[type=minecraft:minecart] run data merge entity @s {Motion:[0.4d,0.0d,0.0d]}");
		holdFreelook();
		pause(300);
		moveMouse(300, 60);
		View turned = view();
		check("freelook turns the camera in a moving minecart: " + turned.yaw(),
				Math.abs(wrap(turned.yaw() - before.yaw())) > 15 && Math.abs(wrap(turned.yaw() - turned.playerYaw())) > 15);
		check("minecart distance: " + turned.distance(), turned.distance() > 3.0 && turned.distance() < 5.0);
		context.takeScreenshot("9-minecart");
		releaseFreelook();
		pause(400);
	}

	// ---- Helpers ----

	private void section(String name, Runnable body) {
		resetEverything();

		try {
			body.run();
		} catch (RuntimeException | AssertionError e) {
			e.printStackTrace();
			check(name + " finished without an error: " + e, false);
		}

		input.releaseKey(InputConstants.KEY_LALT);
	}

	private void resetEverything() {
		OwlLook.CONFIG.reset();
		context.waitTicks(2);
		pause(300);
		command("tp @a 0.5 100 0.5 0 0");
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		context.waitTicks(4);
	}

	private void check(String what, boolean passed) {
		checks++;
		System.out.println("OWLLOOK " + (passed ? "ok   " : "FAIL ") + what);

		if (!passed) {
			failures.add(what);
		}
	}

	private void command(String command) {
		world.getServer().runCommand(command);
		context.waitTicks(3);
	}

	private void holdFreelook() {
		input.holdKey(InputConstants.KEY_LALT);
	}

	private void releaseFreelook() {
		input.releaseKey(InputConstants.KEY_LALT);
	}

	private void tapFreelook() {
		input.holdKey(InputConstants.KEY_LALT);
		context.waitTicks(2);
		input.releaseKey(InputConstants.KEY_LALT);
		context.waitTicks(2);
	}

	private void moveMouse(double x, double y) {
		// Minecraft ignores the first movement after it grabs the cursor.
		input.moveCursor(0, 0);
		input.moveCursor(x, y);
		context.waitTicks(3);
	}

	private void setView(CameraType type) {
		context.runOnClient(mc -> mc.options.setCameraType(type));
		context.waitTicks(2);
	}

	/** The animations run on real time, not on ticks. */
	private void pause(int millis) {
		for (long end = System.nanoTime() + millis * 1_000_000L; System.nanoTime() < end; ) {
			context.waitTick();
		}

		context.waitTick();
	}

	private List<Sample> sampleFor(int millis) {
		List<Sample> samples = new ArrayList<>();
		long start = System.nanoTime();

		while (System.nanoTime() - start < millis * 1_000_000L) {
			context.waitTick();
			samples.add(new Sample(System.nanoTime() / 1_000_000L, view()));
		}

		return samples;
	}

	private void checkSteady(String name, List<Sample> samples, boolean growing) {
		boolean steady = true;
		int between = 0;
		double previous = growing ? 0 : 4;

		for (Sample sample : samples) {
			double distance = sample.view().distance();
			steady &= growing ? distance >= previous - 1e-4 : distance <= previous + 1e-4;
			between += distance > 0.05 && distance < 3.95 ? 1 : 0;
			previous = distance;
		}

		check(name + " moves steadily, seen on the way " + between + " times", steady && between >= 3);
	}

	private void checkDuration(String name, long start, List<Sample> samples, double target, int expected) {
		long end = samples.stream().filter(sample -> Math.abs(sample.view().distance() - target) < 0.001)
				.mapToLong(Sample::millis).findFirst().orElse(Long.MAX_VALUE);
		long took = end - start;
		// The easing is within a millimetre of the end after 94% of the time. The key is read once per tick
		// and frames can be slow, so it may look later than it is, but never earlier.
		check(String.format(Locale.ROOT, "%s takes about %d ms: %d", name, expected, took),
				took > expected * 0.93 && took < expected + 250);
	}

	private View view() {
		return context.computeOnClient(mc -> {
			Camera camera = mc.gameRenderer.mainCamera();
			return new View(camera.position().distanceTo(mc.player.getEyePosition()), camera.yRot(), camera.xRot(),
					mc.player.getYRot(), mc.player.getXRot(), mc.options.getCameraType(), mc.player.position());
		});
	}

	/** How much of the picture above the hotbar isn't nearly black. */
	private static double brightPart(Path screenshot) {
		BufferedImage image;

		try {
			image = ImageIO.read(screenshot.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		int height = image.getHeight() * 3 / 4;
		int bright = 0;

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int rgb = image.getRGB(x, y);
				bright += Math.max(rgb >> 16 & 255, Math.max(rgb >> 8 & 255, rgb & 255)) > 40 ? 1 : 0;
			}
		}

		return Math.round(1000.0 * bright / (height * image.getWidth())) / 1000.0;
	}

	private int hotbarSlot() {
		return context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
	}

	private boolean active() {
		return context.computeOnClient(mc -> OwlLook.FREELOOK.isActive());
	}

	private boolean smartCull() {
		return context.computeOnClient(mc -> mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.smartCull);
	}

	private static boolean near(double actual, double expected) {
		return Math.abs(actual - expected) < EXACT;
	}

	private static float wrap(float degrees) {
		return (float) (degrees - 360.0 * Math.round(degrees / 360.0));
	}

	private static AbstractWidget widget(Minecraft mc, String label) {
		return mc.gui.screen().children().stream()
				.filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
				.filter(widget -> widget.getMessage().getString().startsWith(label))
				.findFirst().orElseThrow(() -> new AssertionError("No widget called " + label));
	}

	private String label(String start) {
		return context.computeOnClient(mc -> widget(mc, start).getMessage().getString());
	}

	/** Clicks with the real mouse handler; {@code across} is 0 for the left end and 1 for the right end. */
	private void clickWidget(String label, double across) {
		double[] position = context.computeOnClient(mc -> {
			AbstractWidget widget = widget(mc, label);
			double x = widget.getX() + 4 + across * (widget.getWidth() - 8);
			double y = widget.getY() + widget.getHeight() / 2.0;
			return new double[] {
				x * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth(),
				y * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight()
			};
		});
		input.setCursorPos(position[0], position[1]);
		context.waitTick();
		input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static void enableNewMinecarts(WorldCreationUiState state) {
		WorldCreationContext old = state.getSettings();
		FeatureFlagSet features = old.dataConfiguration().enabledFeatures()
				.join(FeatureFlagSet.of(FeatureFlags.MINECART_IMPROVEMENTS));
		DataPackConfig packs = new DataPackConfig(List.of("vanilla", "minecart_improvements", "fabric"), List.of());
		state.setSettings(new WorldCreationContext(old.options(), old.datapackDimensions(), old.selectedDimensions(),
				old.worldgenRegistries(), old.dataPackResources(), new WorldDataConfiguration(packs, features),
				old.initialWorldCreationOptions()));
	}
}
