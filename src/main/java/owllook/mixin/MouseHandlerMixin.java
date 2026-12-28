package owllook.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.ScrollWheelHandler;
import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import owllook.OwlLook;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
	/**
	 * The game only gets here when no menu is open, and with the player's scroll sensitivity applied. Saying
	 * that the wheel didn't move keeps the selected hotbar slot, or a spectator's flying speed, as it is.
	 */
	@WrapOperation(
			method = "onScroll",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ScrollWheelHandler;onMouseScroll(DD)Lorg/joml/Vector2i;")
	)
	private Vector2i owllook$zoomInstead(ScrollWheelHandler wheel, double x, double y, Operation<Vector2i> original) {
		return OwlLook.FREELOOK.scrollCamera(y) ? new Vector2i() : original.call(wheel, x, y);
	}
}
