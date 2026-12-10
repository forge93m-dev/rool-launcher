package dev.rool.client.mixin;

import dev.rool.client.Zoom;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public class CameraMixin {
	/** Narrows the field of view while the zoom key is held. */
	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void roolclient$zoom(float partialTick, CallbackInfoReturnable<Float> cir) {
		double factor = Zoom.factor(partialTick);
		if (factor > 1.0001) {
			cir.setReturnValue((float) (cir.getReturnValue() / factor));
		}
	}
}
