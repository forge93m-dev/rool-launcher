package dev.rool.client.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
	/** No hurt camera: the screen does not shake and tilt when you take damage. */
	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void roolclient$noHurtCam(CallbackInfo ci) {
		if (RoolClient.config.flag("nohurtcam", false)) {
			ci.cancel();
		}
	}
}
