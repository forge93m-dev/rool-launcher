package dev.rool.client.compat.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.rool.client.MenuSkin;
import dev.rool.client.Theme;
import dev.rool.client.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EditBox.class)
public abstract class EditBoxSkinMixin {
	/** Text fields get a dark rounded box that lights up green while you type in it. */
	@Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/ResourceLocation;IIII)V"))
	private void roolclient$box(GuiGraphics g, RenderPipeline pipe, ResourceLocation sprite, int x, int y, int w, int h) {
		if (!MenuSkin.widgetsActive()) {
			g.blitSprite(pipe, sprite, x, y, w, h);
			return;
		}
		boolean focused = sprite.getPath().contains("highlighted");
		float r = 4f;
		Ui.roundRect(g, x, y, w, h, r, focused ? Theme.accent() : 0x33FFFFFF);
		Ui.roundRect(g, x + 1, y + 1, w - 2, h - 2, r - 1, 0xE00D1016);
	}
}
