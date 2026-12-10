package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Gui;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class HudOverlayMixin {
	private static boolean roolclient$on(String key, boolean fallback) {
		return RoolClient.config.flag("cleanscreen", false) && RoolClient.config.flag(key, fallback);
	}

	/** Clean Screen: the pumpkin and powder snow pictures. */
	@Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
	private void roolclient$texture(GuiGraphicsExtractor g, Identifier texture, float alpha, CallbackInfo ci) {
		if (roolclient$on("clean.pumpkin", true)) {
			ci.cancel();
		}
	}

	/** Clean Screen: the dark edges. */
	@Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
	private void roolclient$vignette(GuiGraphicsExtractor g, Entity camera, CallbackInfo ci) {
		if (roolclient$on("clean.vignette", true)) {
			ci.cancel();
		}
	}

	/** Clean Screen: the purple swirl of a nether portal. */
	@Inject(method = "extractPortalOverlay", at = @At("HEAD"), cancellable = true)
	private void roolclient$portal(GuiGraphicsExtractor g, float alpha, CallbackInfo ci) {
		if (roolclient$on("clean.portal", true)) {
			ci.cancel();
		}
	}

	/** Clean Screen: the black frame of the spyglass. */
	@Inject(method = "extractSpyglassOverlay", at = @At("HEAD"), cancellable = true)
	private void roolclient$spyglass(GuiGraphicsExtractor g, float scale, CallbackInfo ci) {
		if (roolclient$on("clean.spyglass", false)) {
			ci.cancel();
		}
	}
}
