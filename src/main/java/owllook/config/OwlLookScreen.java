package owllook.config;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import owllook.OwlLook;
import owllook.config.OwlLookConfig.KeyMode;

/**
 * The settings menu. It sticks to widgets that are binary compatible from 26.2 to 26.4: CycleButton,
 * the render methods and the fields of AbstractWidget are not.
 */
public final class OwlLookScreen extends Screen {
	private static final int ROW_WIDTH = 220;
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_SPACING = 4;
	private static final int FOOTER_BUTTON_WIDTH = 106;
	private static final int FOOTER_SPACING = 8;
	private static final double DISTANCE_STEP = 0.5;
	private static final double ANIMATION_STEP = 50;

	private final OwlLookConfig config = OwlLook.CONFIG;
	private final @Nullable Screen parent;

	public OwlLookScreen(@Nullable Screen parent) {
		super(Component.translatable("owllook.settings.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
		layout.addTitleHeader(title, font);

		LinearLayout rows = layout.addToContents(LinearLayout.vertical().spacing(ROW_SPACING));
		rows.addChild(withTooltip("zoom_distance", new Slider(
				"zoom_distance",
				OwlLookConfig.MIN_DISTANCE, OwlLookConfig.MAX_DISTANCE, DISTANCE_STEP,
				config.zoomDistance, value -> config.zoomDistance = (float) value,
				OwlLookScreen::distanceText)));
		rows.addChild(withTooltip("scroll_to_zoom", onOffButton(
				"scroll_to_zoom",
				() -> config.scrollToZoom,
				() -> config.scrollToZoom = !config.scrollToZoom)));
		rows.addChild(withTooltip("camera_collisions", onOffButton(
				"camera_collisions",
				() -> config.cameraCollisions,
				() -> config.cameraCollisions = !config.cameraCollisions)));
		rows.addChild(withTooltip("apply_to_f5", onOffButton(
				"apply_to_f5",
				() -> config.applyToF5,
				() -> config.applyToF5 = !config.applyToF5)));
		rows.addChild(withTooltip("zoom_out_animation", new Slider(
				"zoom_out_animation",
				0, OwlLookConfig.MAX_ANIMATION_MILLIS, ANIMATION_STEP,
				config.zoomOutMillis, value -> config.zoomOutMillis = (int) value,
				OwlLookScreen::animationText)));
		rows.addChild(withTooltip("zoom_in_animation", new Slider(
				"zoom_in_animation",
				0, OwlLookConfig.MAX_ANIMATION_MILLIS, ANIMATION_STEP,
				config.zoomInMillis, value -> config.zoomInMillis = (int) value,
				OwlLookScreen::animationText)));
		rows.addChild(withTooltip("key_mode", button(
				"key_mode",
				() -> Component.translatable(config.keyMode == KeyMode.HOLD
						? "owllook.settings.key_mode.hold"
						: "owllook.settings.key_mode.toggle"),
				() -> config.keyMode = config.keyMode == KeyMode.HOLD ? KeyMode.TOGGLE : KeyMode.HOLD)));

		LinearLayout footer = layout.addToFooter(LinearLayout.horizontal().spacing(FOOTER_SPACING));
		footer.addChild(Button.builder(Component.translatable("owllook.settings.reset"), button -> {
			config.reset();
			rebuildWidgets();
		}).width(FOOTER_BUTTON_WIDTH).build());
		footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.width(FOOTER_BUTTON_WIDTH).build());

		layout.arrangeElements();
		layout.visitWidgets(this::addRenderableWidget);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void removed() {
		config.save(OwlLook.CONFIG_FILE);
	}

	private static <T extends AbstractWidget> T withTooltip(String setting, T widget) {
		widget.setTooltip(Tooltip.create(Component.translatable("owllook.settings." + setting + ".tooltip")));
		return widget;
	}

	private static Button onOffButton(String setting, BooleanSupplier isOn, Runnable flip) {
		return button(setting, () -> isOn.getAsBoolean() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, flip);
	}

	private static Button button(String setting, Supplier<Component> value, Runnable change) {
		return Button.builder(label(setting, value.get()), button -> {
			change.run();
			button.setMessage(label(setting, value.get()));
		}).width(ROW_WIDTH).build();
	}

	private static Component label(String setting, Component value) {
		return CommonComponents.optionNameValue(Component.translatable("owllook.settings." + setting), value);
	}

	private static Component distanceText(double blocks) {
		String number = blocks == Math.rint(blocks) ? Integer.toString((int) blocks) : Double.toString(blocks);
		return Component.translatable(blocks == 1 ? "owllook.settings.block" : "owllook.settings.blocks", number);
	}

	private static Component animationText(double millis) {
		return millis == 0
				? CommonComponents.OPTION_OFF
				: Component.translatable("owllook.settings.milliseconds", (int) millis);
	}

	private static final class Slider extends AbstractSliderButton {
		private final String setting;
		private final double min;
		private final double max;
		private final double step;
		private final DoubleConsumer setter;
		private final DoubleFunction<Component> text;

		Slider(String setting, double min, double max, double step, double current, DoubleConsumer setter,
				DoubleFunction<Component> text) {
			super(0, 0, ROW_WIDTH, ROW_HEIGHT, CommonComponents.EMPTY, (current - min) / (max - min));
			this.setting = setting;
			this.min = min;
			this.max = max;
			this.step = step;
			this.setter = setter;
			this.text = text;
			updateMessage();
		}

		// The handle itself doesn't snap to the steps: the arrow keys move it by less than one step, so
		// they would never get anywhere.
		private double steppedValue() {
			return Math.round((min + value * (max - min)) / step) * step;
		}

		@Override
		protected void updateMessage() {
			setMessage(label(setting, text.apply(steppedValue())));
		}

		@Override
		protected void applyValue() {
			setter.accept(steppedValue());
		}
	}
}
