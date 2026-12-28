package owllook.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import owllook.OwlLook;

@Mixin(Entity.class)
abstract class EntityMixin {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void owllook$turnCameraInstead(double mouseX, double mouseY, CallbackInfo ci) {
		if (OwlLook.FREELOOK.turnCamera((Entity) (Object) this, mouseX, mouseY)) {
			ci.cancel();
		}
	}
}
