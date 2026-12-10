package dev.rool.client.compat.mixin;

import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import dev.rool.client.MenuSkin;
import dev.rool.client.Theme;
import dev.rool.client.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractSliderButton.class)
public abstract class SliderSkinMixin {
	private static final String BLIT = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/ResourceLocation;IIIII)V";

	/** The slider's track. */
	@Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = BLIT, ordinal = 0))
	private void roolclient$track(GuiGraphics g, Function<ResourceLocation, RenderType> pipe, ResourceLocation sprite, int x, int y, int w, int h, int color) {
		if (!MenuSkin.widgetsActive()) {
			g.blitSprite(pipe, sprite, x, y, w, h, color);
			return;
		}
		Ui.roundRect(g, x, y, w, h, 4, 0x40FFFFFF);
		Ui.roundRect(g, x + 1, y + 1, w - 2, h - 2, 3, 0xB0141720);
	}

	/** The slider's handle. */
	@Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = BLIT, ordinal = 1))
	private void roolclient$handle(GuiGraphics g, Function<ResourceLocation, RenderType> pipe, ResourceLocation sprite, int x, int y, int w, int h, int color) {
		if (!MenuSkin.widgetsActive()) {
			g.blitSprite(pipe, sprite, x, y, w, h, color);
			return;
		}
		boolean hot = sprite.getPath().contains("highlighted");
		Ui.roundRect(g, x, y + 1, w, h - 2, 2, hot ? Theme.accent() : 0xFFDDE3EC);
	}
}
