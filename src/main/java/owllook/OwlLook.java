package owllook;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import owllook.config.OwlLookConfig;
import owllook.config.OwlLookScreen;

public final class OwlLook implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("OwlLook");
	public static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("owllook.json");
	public static final OwlLookConfig CONFIG = OwlLookConfig.load(CONFIG_FILE);
	public static final FreelookController FREELOOK = new FreelookController(CONFIG);

	private static final KeyMapping.Category CATEGORY =
			KeyMapping.Category.register(Identifier.fromNamespaceAndPath("owllook", "main"));

	// Key codes and key types differ between Minecraft versions (26.3 moved from GLFW to SDL), and the
	// compiler would copy an InputConstants.KEY_* number into the jar. Looking keys up by name is what
	// lets one jar work everywhere.
	public static final KeyMapping FREELOOK_KEY =
			createKey("key.owllook.freelook", InputConstants.getKey("key.keyboard.left.alt"));
	public static final KeyMapping SETTINGS_KEY = createKey("key.owllook.settings", InputConstants.UNKNOWN);

	private static KeyMapping createKey(String name, InputConstants.Key defaultKey) {
		return new KeyMapping(name, defaultKey.getType(), defaultKey.getValue(), CATEGORY);
	}

	@Override
	public void onInitializeClient() {
		KeyMappingHelper.registerKeyMapping(FREELOOK_KEY);
		KeyMappingHelper.registerKeyMapping(SETTINGS_KEY);
		ClientTickEvents.END_CLIENT_TICK.register(OwlLook::onTick);
	}

	private static void onTick(Minecraft client) {
		FREELOOK.tick(client, FREELOOK_KEY);

		if (SETTINGS_KEY.consumeClick()) {
			client.gui.setScreen(new OwlLookScreen(client.gui.screen()));
		}
	}
}
