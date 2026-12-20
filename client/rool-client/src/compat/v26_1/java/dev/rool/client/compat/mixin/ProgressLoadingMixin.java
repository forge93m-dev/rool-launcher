package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import dev.rool.client.StartupSplash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ProgressScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ProgressScreen.class)
public class ProgressLoadingMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void roolclient$progress(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (RoolClient.config.flag("startscreen", true)) {
			StartupSplash.drawLoading(g, Minecraft.getInstance(), ((ProgressScreen) (Object) this).getTitle().getString());
			ci.cancel();
		}
	}
}
