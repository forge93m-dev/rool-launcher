package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import dev.rool.client.StartupSplash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public class WorldMessageMixin {
	/** The game's plain "Loading level", "Saving level" and similar screens get the same look as the world loading screen. */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void roolclient$message(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		Object self = this;
		if ((self instanceof GenericMessageScreen || self instanceof ProgressScreen) && RoolClient.config.flag("startscreen", true)) {
			StartupSplash.drawLoading(g, Minecraft.getInstance(), ((Screen) self).getTitle().getString());
			ci.cancel();
		}
	}
}
