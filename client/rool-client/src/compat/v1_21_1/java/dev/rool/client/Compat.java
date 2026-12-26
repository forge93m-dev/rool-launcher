package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import dev.rool.client.compat.PlayerRenderState;
import dev.rool.client.compat.StateModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** The few calls that differ between Minecraft versions. This is the one for 1.21.1. */
public final class Compat {
	private Compat() {}

	public static boolean keyDown(int key) {
		return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key);
	}

	public static String keyName(int code) {
		return InputConstants.Type.KEYSYM.getOrCreate(code).getDisplayName().getString();
	}

	public static Screen optionsScreen(Screen parent, Options options) {
		return new OptionsScreen(parent, options);
	}

	/** Draws a worn model (wings, hat ...) for a player straight into the game's buffers. */
	public static void submitModel(MultiBufferSource buffers, StateModel model, PlayerRenderState state, PoseStack poseStack, RenderType type, int light, int overlay, int outline) {
		model.setupAnim(state);
		VertexConsumer vc = buffers.getBuffer(type);
		model.renderToBuffer(poseStack, vc, light, overlay, -1);
	}


	/** A model drawn in a menu (the player, a cape, a hat ...): scale is pixels per block, rotX and rotY are degrees. */
	public static void skin(GuiGraphics g, dev.rool.client.compat.SimpleModel model, ResourceLocation texture, float scale, float rotX, float rotY, float pivotY, int x0, int y0, int x1, int y1) {
		// the menus may draw under a scaled pose; this version's scissor and models want plain screen coordinates
		org.joml.Matrix4f m = g.pose().last().pose();
		org.joml.Vector3f a = m.transformPosition(x0, y0, 0f, new org.joml.Vector3f());
		org.joml.Vector3f b = m.transformPosition(x1, y1, 0f, new org.joml.Vector3f());
		float cx = (a.x + b.x) / 2f;
		float cy = (a.y + b.y) / 2f;
		if (pivotY == -1.0625f) {
			pivotY += 0.3f; // single cosmetics in their cards sit a little higher
		}
		g.enableScissor(Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
		PoseStack ps = new PoseStack();
		ps.translate(cx, cy, 50f);
		ps.scale(scale, scale, -scale);
		ps.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180f));
		ps.mulPose(com.mojang.math.Axis.XP.rotationDegrees(rotX));
		ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(rotY));
		ps.translate(0f, pivotY, 0f);
		ps.scale(-1f, -1f, 1f);
		ps.translate(0f, -1.501f, 0f);
		com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
		model.renderToBuffer(ps, g.bufferSource().getBuffer(model.renderType(texture)), 15728880, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, -1);
		g.flush();
		com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		// what the menu draws next (buttons, names) belongs on top of the model, not inside it
		com.mojang.blaze3d.systems.RenderSystem.depthMask(true);
		com.mojang.blaze3d.systems.RenderSystem.clear(256, false);
		g.disableScissor();
	}

	/** The chat of the player. */
	public static ChatComponent chat(Minecraft mc) {
		return mc.gui.getChat();
	}

	/** Whether skin() places its box through the current pose itself, so it must be given the menu's own numbers. */
	public static final boolean SKIN_FOLLOWS_POSE = true;

	public static final boolean MODELS_IN_MENUS = true;

	/** The screen that is open, or null. */
	public static Screen screen(Minecraft mc) {
		return mc.screen;
	}

	/** Takes a screenshot (developer checks). */
	public static void shot(Minecraft mc) {
		net.minecraft.client.Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), m -> mc.execute(() -> chat(mc).addMessage(m)));
	}

	/** The loading overlay that covers the game while it starts, or null. */
	public static Object overlay(Minecraft mc) {
		return mc.getOverlay();
	}

	/** Registers a picture as a texture under id. */
	public static void texture(ResourceLocation id, java.util.function.Supplier<String> name, com.mojang.blaze3d.platform.NativeImage image, boolean upload) {
		net.minecraft.client.renderer.texture.DynamicTexture t = new net.minecraft.client.renderer.texture.DynamicTexture(image);
		Minecraft.getInstance().getTextureManager().register(id, t);
		if (upload) {
			t.upload();
		}
	}

	/** Draws part of a texture: x, y, u, v, drawn width and height, the part of the texture used, the whole texture, tint. */
	public static void blit(GuiGraphics g, ResourceLocation tex, int x, int y, float u, float v, int w, int h, int rw, int rh, int tw, int th, int argb) {
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
		tint(g, argb);
		g.blit(tex, x, y, w, h, u, v, rw, rh, tw, th);
		g.setColor(1f, 1f, 1f, 1f);
	}

	public static void blit(GuiGraphics g, ResourceLocation tex, int x, int y, float u, float v, int w, int h, int tw, int th, int argb) {
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
		tint(g, argb);
		g.blit(tex, x, y, u, v, w, h, tw, th);
		g.setColor(1f, 1f, 1f, 1f);
	}

	private static void tint(GuiGraphics g, int argb) {
		g.setColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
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
		// this Minecraft version delivers typed letters to every screen without asking
	}

	/** A menu sound at a chosen pitch and loudness. */
	public static net.minecraft.client.resources.sounds.SoundInstance uiSound(net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound, float pitch, float volume) {
		return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound.value(), pitch, volume);
	}

	/** Draws faces worked out by us, with the pose the models are drawn with. */
	public static void submitQuads(MultiBufferSource buffers, PoseStack poseStack, RenderType type,
			java.util.function.BiConsumer<PoseStack.Pose, com.mojang.blaze3d.vertex.VertexConsumer> faces) {
		faces.accept(poseStack.last(), buffers.getBuffer(type));
	}
}
