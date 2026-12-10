package dev.rool.client.mixin;

import dev.rool.client.MenuSkin;
import net.minecraft.client.gui.components.SplashRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SplashRenderer.class)
public class SplashRendererMixin {
	/** The yellow splash text would sit on top of the new title screen. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void roolclient$hideSplash(CallbackInfo ci) {
		if (MenuSkin.active()) {
			ci.cancel();
		}
	}
}
