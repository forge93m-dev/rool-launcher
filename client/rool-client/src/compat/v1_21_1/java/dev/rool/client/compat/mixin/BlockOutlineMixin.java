package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(LevelRenderer.class)
public class BlockOutlineMixin {
	/** Block Outline: the colour of the line around the block you look at (this version has no option for how thick it is). */
	@ModifyArgs(method = "renderHitOutline", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;renderShape(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/shapes/VoxelShape;DDDFFFF)V"))
	private void roolclient$outlineColor(Args args) {
		if (!RoolClient.config.flag("blockoutline", false)) {
			return;
		}
		int argb;
		if (RoolClient.config.flag("blockoutline.rainbow", false)) {
			argb = 0xFF000000 | (java.awt.Color.HSBtoRGB((System.currentTimeMillis() % 4000L) / 4000f, 0.85f, 1f) & 0xFFFFFF);
		} else {
			argb = RoolClient.config.color("blockoutline.color", 0xFFFFFFFF);
		}
		args.set(6, (argb >> 16 & 255) / 255f);
		args.set(7, (argb >> 8 & 255) / 255f);
		args.set(8, (argb & 255) / 255f);
		args.set(9, (argb >>> 24) / 255f);
	}
}
