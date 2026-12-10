package dev.rool.client.compat.mixin;

import dev.rool.client.RoolClient;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LevelRenderer.class)
public class BlockOutlineMixin {
	/** Block Outline: the colour of the line around the block you look at. */
	@ModifyVariable(method = "renderHitOutline", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private int roolclient$outlineColor(int color) {
		if (!RoolClient.config.flag("blockoutline", false)) {
			return color;
		}
		if (RoolClient.config.flag("blockoutline.rainbow", false)) {
			int rgb = java.awt.Color.HSBtoRGB((System.currentTimeMillis() % 4000L) / 4000f, 0.85f, 1f);
			return 0xFF000000 | (rgb & 0xFFFFFF);
		}
		return RoolClient.config.color("blockoutline.color", 0xFFFFFFFF);
	}

	/** Block Outline: how thick the line is. */
	@ModifyVariable(method = "renderHitOutline", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private float roolclient$outlineWidth(float width) {
		return RoolClient.config.flag("blockoutline", false) ? width * RoolClient.config.number("blockoutline.width", 1f) : width;
	}
}
