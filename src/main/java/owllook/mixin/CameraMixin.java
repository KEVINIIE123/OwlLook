package owllook.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import owllook.OwlLook;

@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	private Entity entity;

	/** The first call is for riding a minecart with the new minecart physics, the second for everything else. */
	@WrapOperation(
			method = "alignWithEntity",
			at = {
				@At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 0),
				@At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V", ordinal = 1)
			},
			require = 2
	)
	private void owllook$useFreelookAngles(Camera camera, float yaw, float pitch, Operation<Void> original) {
		if (OwlLook.FREELOOK.updateAngles(minecraft.options, entity, yaw, pitch)) {
			original.call(camera, OwlLook.FREELOOK.yaw(), OwlLook.FREELOOK.pitch());
		} else {
			original.call(camera, yaw, pitch);
		}
	}

	@WrapOperation(
			method = "alignWithEntity",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F")
	)
	private float owllook$useConfiguredDistance(Camera camera, float distance, Operation<Float> original) {
		return OwlLook.FREELOOK.cameraDistance(distance, limited -> original.call(camera, limited));
	}

	/**
	 * Vanilla stops hiding "unreachable" chunks for spectators inside a solid block. A camera that goes
	 * through walls needs the same, or the world disappears around it.
	 */
	@ModifyExpressionValue(
			method = "extractRenderState",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z")
	)
	private boolean owllook$showWorldFromInsideBlocks(boolean spectator) {
		return spectator || OwlLook.FREELOOK.ignoresBlocks(minecraft.options);
	}
}
