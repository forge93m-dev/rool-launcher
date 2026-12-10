package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public class ScreenFireMixin {
	/** Low Fire: the burning picture on the screen is moved down. */
	@Inject(method = "submitFire", at = @At("HEAD"))
	private static void roolclient$lowFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite, CallbackInfo ci) {
		if (RoolClient.config.flag("lowfire", false)) {
			poseStack.translate(0f, -RoolClient.config.number("lowfire.amount", 0.35f), 0f);
		}
	}

	/** Low Fire: the fire can also be made see-through. */
	@ModifyArg(method = "buildFireQuad", index = 8,
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;buildSpriteQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;FFFFFI)V"))
	private static int roolclient$fireOpacity(int color) {
		if (!RoolClient.config.flag("lowfire", false)) {
			return color;
		}
		int alpha = Math.round(255 * Math.max(0f, Math.min(1f, RoolClient.config.number("lowfire.alpha", 1f))));
		return (alpha << 24) | (color & 0xFFFFFF);
	}

	/** Clear Water: nothing is laid over the screen under water. */
	@Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
	private static void roolclient$clearWater(net.minecraft.client.renderer.state.level.PlayerRenderState.WaterOverlay overlay, PoseStack poseStack, SubmitNodeCollector collector, CallbackInfo ci) {
		if (RoolClient.config.flag("clearwater", false)) {
			ci.cancel();
		}
	}
}
