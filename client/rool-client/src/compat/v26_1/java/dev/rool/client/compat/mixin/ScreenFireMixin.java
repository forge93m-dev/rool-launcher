package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.RoolClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Minecraft 26.1: the fire is drawn in one method with its quad built inline, so there is no opacity option here. */
@Mixin(ScreenEffectRenderer.class)
public class ScreenFireMixin {
	/** Low Fire: the burning picture on the screen is moved down. */
	@Inject(method = "renderFire", at = @At("HEAD"))
	private static void roolclient$lowFire(PoseStack poseStack, MultiBufferSource buffers, TextureAtlasSprite sprite, CallbackInfo ci) {
		if (RoolClient.config.flag("lowfire", false)) {
			poseStack.translate(0f, -RoolClient.config.number("lowfire.amount", 0.35f), 0f);
		}
	}

	/** Clear Water: nothing is laid over the screen under water. */
	@Inject(method = "renderWater", at = @At("HEAD"), cancellable = true)
	private static void roolclient$clearWater(Minecraft mc, PoseStack poseStack, MultiBufferSource buffers, CallbackInfo ci) {
		if (RoolClient.config.flag("clearwater", false)) {
			ci.cancel();
		}
	}
}
