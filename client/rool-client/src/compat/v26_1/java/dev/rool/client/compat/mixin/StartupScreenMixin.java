package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import dev.rool.client.StartupSplash;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LoadingOverlay.class)
public class StartupScreenMixin {
	@Shadow
	private long fadeOutStart;
	@Shadow
	private long fadeInStart;
	@Shadow
	private boolean fadeIn;

	private static boolean roolclient$on() {
		return RoolClient.config.flag("startscreen", true);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void roolclient$restart(CallbackInfo ci) {
		StartupSplash.reset();
	}

	/** The red Mojang background becomes a plain dark one. */
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Ljava/util/function/IntSupplier;getAsInt()I"))
	private int roolclient$background(IntSupplier brand) {
		return roolclient$on() ? 0xFF0A0D12 : brand.getAsInt();
	}

	/** The Mojang logo is drawn fully transparent. */
	@Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;white(F)I"))
	private int roolclient$noMojangLogo(float alpha) {
		return roolclient$on() ? 0 : net.minecraft.util.ARGB.white(alpha);
	}

	/** The game would start fading out the moment it has loaded; it waits until the animation is done. */
	@Inject(method = "isReadyToFadeOut", at = @At("RETURN"), cancellable = true)
	private void roolclient$waitForSplash(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
		if (roolclient$on() && cir.getReturnValueZ() && !StartupSplash.finished()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "extractProgressBar", at = @At("HEAD"), cancellable = true)
	private void roolclient$noBar(CallbackInfo ci) {
		if (roolclient$on()) {
			ci.cancel();
		}
	}

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void roolclient$splash(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
		if (!roolclient$on()) {
			return;
		}
		long now = Util.getMillis();
		float out = fadeOutStart > -1L ? (now - fadeOutStart) / 1000f : -1f;
		float in = fadeInStart > -1L ? (now - fadeInStart) / 500f : -1f;
		float alpha;
		if (out >= 1f) {
			alpha = 1f - Math.max(0f, Math.min(1f, out - 1f));
		} else {
			alpha = fadeIn ? Math.max(0f, Math.min(1f, in)) : 1f;
		}
		StartupSplash.draw(g, alpha);
	}
}
