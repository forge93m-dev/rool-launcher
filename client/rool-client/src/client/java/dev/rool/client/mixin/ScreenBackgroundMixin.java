package dev.rool.client.mixin;

import dev.rool.client.MenuSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public abstract class ScreenBackgroundMixin {
	/** Another mod's settings screen drawn inside the Rool menu must not blur the game again. */
	@Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
	private void roolclient$noSecondBlur(GuiGraphicsExtractor g, CallbackInfo ci) {
		if (dev.rool.client.EmbeddedScreens.active) {
			ci.cancel();
		}
	}

	/** Screens without a world behind them keep the turning panorama, with one flat dark tint over it so the menus read clearly. */
	@Inject(method = "extractPanorama", at = @At("RETURN"))
	private void roolclient$tint(GuiGraphicsExtractor g, float partialTick, CallbackInfo ci) {
		if (MenuSkin.active() && dev.rool.client.RoolClient.config.flag("menus.bg", true)) {
			Screen s = (Screen) (Object) this;
			dev.rool.client.LiveBackground.draw(g, s.width, s.height);
			g.fill(0, 0, s.width, s.height, 0x70070A10);
		}
	}
}
