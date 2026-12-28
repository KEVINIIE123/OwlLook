package owllook.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import owllook.OwlLook;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	/** Hides the player's own model for the moment the camera is still leaving, or already back in, its head. */
	@ModifyExpressionValue(
			method = "extractVisibleEntities",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;isDetached()Z")
	)
	private boolean owllook$hideOwnHead(boolean detached) {
		return detached && !OwlLook.FREELOOK.isInsideHead();
	}

	/**
	 * Since 26.4, being inside a block covers the screen based on where the camera is instead of the
	 * player's eyes. For a camera that may go through blocks that would mean seeing nothing at all.
	 *
	 * <p>Not required, because this method doesn't exist in 26.2. The in-game tests check that the view is
	 * clear in every version.
	 */
	@ModifyExpressionValue(
			method = "extractPlayerState",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;getViewBlockingState"),
			require = 0
	)
	private @Nullable BlockState owllook$seeFromInsideBlocks(@Nullable BlockState blocking) {
		return OwlLook.FREELOOK.ignoresBlocks(minecraft.options) ? null : blocking;
	}
}
