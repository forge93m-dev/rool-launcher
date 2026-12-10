package dev.rool.client.mixin;

import dev.rool.client.MenuSkin;
import dev.rool.client.Theme;
import dev.rool.client.Ui;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractButton.class)
public abstract class ButtonSkinMixin {
	@Unique private float roolHover;
	@Unique private long roolLast;

	/** Draws every button in every screen as a smooth rounded pill instead of the game's stone texture. */
	@Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/ResourceLocation;IIIII)V"))
	private void roolclient$pill(GuiGraphics g, Function<ResourceLocation, RenderType> fn, ResourceLocation sprite, int sx, int sy, int sw, int sh, int color) {
		if (!MenuSkin.widgetsActive()) {
			g.blitSprite(fn, sprite, sx, sy, sw, sh, color);
			return;
		}
		AbstractWidget w = (AbstractWidget) (Object) this;
		long now = System.nanoTime();
		float dt = roolLast == 0 ? 1f : Math.min(0.05f, (now - roolLast) / 1_000_000_000f);
		roolLast = now;
		boolean on = w.active;
		roolHover += ((on && (w.isHovered() || w.isFocused()) ? 1f : 0f) - roolHover) * Math.min(1f, dt * 14f);
		float t = roolHover;
		int grow = Math.round(t * 1.5f);
		int x = w.getX() - grow;
		int y = w.getY() - grow;
		int bw = w.getWidth() + grow * 2;
		int bh = w.getHeight() + grow * 2;
		float r = 4f;
		int edge = MenuSkin.mix(on ? 0x2EFFFFFF : 0x1AFFFFFF, Theme.accent(), t * 0.85f);
		int fill = MenuSkin.mix(0xB0141720, 0xC01B2029, t);
		Ui.roundRect(g, x, y, bw, bh, r, edge);
		Ui.roundRect(g, x + 1, y + 1, bw - 2, bh - 2, r - 1, fill);
	}
}
