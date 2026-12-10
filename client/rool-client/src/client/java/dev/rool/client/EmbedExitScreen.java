package dev.rool.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The "parent" given to a settings screen shown inside the Rool menu. When that screen is done it switches to this
 * one; this one hands the game straight back to the Rool menu (and draws the menu meanwhile, so nothing flashes).
 */
public final class EmbedExitScreen extends Screen {
	private final RoolMenuScreen menu;

	public EmbedExitScreen(RoolMenuScreen menu) {
		super(Component.empty());
		this.menu = menu;
	}

	@Override
	protected void init() {
		menu.embeddedFinished();
		this.minecraft.execute(() -> this.minecraft.setScreenAndShow(menu));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		menu.extractRenderState(g, mx, my, partialTick);
	}
}
