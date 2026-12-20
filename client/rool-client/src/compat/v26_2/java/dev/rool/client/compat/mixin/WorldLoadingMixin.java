package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import dev.rool.client.StartupSplash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelLoadingScreen.class)
public class WorldLoadingMixin {
	@Shadow
	private LevelLoadingScreen.Reason reason;

	/** Joining a world shows the world's name and a turning ring on a dark screen (portals keep the game's own picture). */
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void roolclient$loading(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (RoolClient.config.flag("startscreen", true) && reason == LevelLoadingScreen.Reason.OTHER) {
			StartupSplash.drawLoading(g, Minecraft.getInstance(), "");
			ci.cancel();
		}
	}
}
