package dev.rool.client.mixin;

import dev.rool.client.MenuSkin;
import net.minecraft.client.gui.components.LogoRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LogoRenderer.class)
public class LogoRendererMixin {
	/** The title screen draws its own heading, so the game's logo is skipped. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void roolclient$hideLogo(CallbackInfo ci) {
		if (MenuSkin.active()) {
			ci.cancel();
		}
	}
}
