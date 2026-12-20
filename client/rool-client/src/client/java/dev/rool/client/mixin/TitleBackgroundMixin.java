package dev.rool.client.mixin;

import dev.rool.client.MenuSkin;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TitleScreen.class)
public abstract class TitleBackgroundMixin {
	/** The title screen never blurs its panorama; a soft blur (the player's own menu blur setting) makes it calm behind the buttons. */
	@Inject(method = "extractBackground", at = @At("RETURN"))
	private void roolclient$soften(GuiGraphicsExtractor g, int mx, int my, float partialTick, CallbackInfo ci) {
		if (MenuSkin.active() && dev.rool.client.RoolClient.config.flag("menus.bg", true)) {
			net.minecraft.client.gui.screens.Screen self = (net.minecraft.client.gui.screens.Screen) (Object) this;
			dev.rool.client.LiveBackground.draw(g, self.width, self.height);
			((ScreenInvoker) (Object) this).roolclient$blur(g);
		}
	}
}
