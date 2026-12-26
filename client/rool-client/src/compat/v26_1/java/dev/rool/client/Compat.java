package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/** The few calls that differ between Minecraft versions. This is the one for 26.1. */
public final class Compat {
	private Compat() {}

	public static boolean keyDown(int key) {
		return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);
	}

	public static String keyName(int code) {
		return InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
	}

	public static Screen optionsScreen(Screen parent, Options options) {
		return new OptionsScreen(parent, options, false);
	}

	public static <S> void submitModel(SubmitNodeCollector collector, Model<? super S> model, S state, PoseStack poseStack, RenderType type, int light, int overlay, int outline) {
		collector.submitModel(model, state, poseStack, type, light, overlay, outline, null);
	}

	/** The chat of the player. */
	public static ChatComponent chat(Minecraft mc) {
		return mc.gui.getChat();
	}

	/** A model drawn in a menu (the player, a cape, a hat ...): scale is pixels per block, rotX and rotY are turns in degrees. */
	public static void skin(GuiGraphicsExtractor g, Model.Simple model, Identifier texture, float scale, float rotX, float rotY, float pivotY, int x0, int y0, int x1, int y1) {
		// This version only draws the player's own model in menus, so other models show as a flat picture of their texture.
		int w = x1 - x0;
		int h = y1 - y0;
		int size = Math.min(w, h) * 3 / 4;
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture, x0 + (w - size) / 2, y0 + (h - size) / 2, 0f, 0f, size, size, 64, 64, 64, 64, 0xFFFFFFFF);
	}

	/** Whether skin() places its box through the current pose itself, so it must be given the menu's own numbers. */
	public static final boolean SKIN_FOLLOWS_POSE = false;

	public static final boolean MODELS_IN_MENUS = false;

	/** The screen that is open, or null. */
	public static Screen screen(Minecraft mc) {
		return mc.screen;
	}

	/** Takes a screenshot (developer checks). */
	public static void shot(Minecraft mc) {
		net.minecraft.client.Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), m -> mc.execute(() -> chat(mc).addClientSystemMessage(m)));
	}

	/** The loading overlay that covers the game while it starts, or null. */
	public static Object overlay(Minecraft mc) {
		return mc.getOverlay();
	}

	/** Registers a picture as a texture under id. */
	public static void texture(Identifier id, java.util.function.Supplier<String> name, com.mojang.blaze3d.platform.NativeImage image, boolean upload) {
		net.minecraft.client.renderer.texture.DynamicTexture t = new net.minecraft.client.renderer.texture.DynamicTexture(name, image);
		Minecraft.getInstance().getTextureManager().register(id, t);
		if (upload) {
			t.upload();
		}
	}

	/** Draws part of a texture: x, y, u, v, drawn width and height, the part of the texture used, the whole texture, tint. */
	public static void blit(GuiGraphicsExtractor g, Identifier tex, int x, int y, float u, float v, int w, int h, int rw, int rh, int tw, int th, int argb) {
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex, x, y, u, v, w, h, rw, rh, tw, th, argb);
	}

	public static void blit(GuiGraphicsExtractor g, Identifier tex, int x, int y, float u, float v, int w, int h, int tw, int th, int argb) {
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex, x, y, u, v, w, h, tw, th, argb);
	}

	public static boolean visible(net.minecraft.client.gui.components.AbstractWidget w) {
		return w.visible;
	}

	public static void hide(net.minecraft.client.gui.components.AbstractWidget w) {
		w.visible = false;
	}

	/** The sound of a menu button. */
	public static net.minecraft.client.resources.sounds.SoundInstance click() {
		return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F);
	}

	/** Minecraft 26.x only delivers typed letters while a text box asks for text input; a custom search bar asks the same way. */
	public static void textInput(Object owner, boolean on) {
		net.minecraft.client.Minecraft.getInstance().textInputManager().onTextInputFocusChange(on);
	}

	/** A menu sound at a chosen pitch and loudness. */
	public static net.minecraft.client.resources.sounds.SoundInstance uiSound(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float pitch, float volume) {
		return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound.value(), pitch, volume);
	}

	/** Draws faces worked out by us, with the pose the models are drawn with. */
	public static void submitQuads(SubmitNodeCollector collector, PoseStack poseStack, RenderType type,
			java.util.function.BiConsumer<PoseStack.Pose, com.mojang.blaze3d.vertex.VertexConsumer> faces) {
		collector.submitCustomGeometry(poseStack, type, (pose, buffer) -> faces.accept(pose, buffer));
	}
}
