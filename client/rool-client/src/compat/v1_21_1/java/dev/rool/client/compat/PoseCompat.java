package dev.rool.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;

/** 1.21.4 draws 2D with the normal 3D pose stack; these keep the shared 2D calls working. */
public final class PoseCompat {
	private PoseCompat() {}

	public static void translate(PoseStack pose, double x, double y) {
		pose.translate(x, y, 0);
	}

	public static void scale(PoseStack pose, double x, double y) {
		pose.scale((float) x, (float) y, 1f);
	}

	/** The scissor of this version works in screen coordinates and ignores the pose, so the box is moved through the pose first. */
	public static void scissor(net.minecraft.client.gui.GuiGraphics g, int x0, int y0, int x1, int y1) {
		org.joml.Matrix4f m = g.pose().last().pose();
		org.joml.Vector3f a = m.transformPosition(x0, y0, 0f, new org.joml.Vector3f());
		org.joml.Vector3f b = m.transformPosition(x1, y1, 0f, new org.joml.Vector3f());
		g.enableScissor(Math.round(a.x), Math.round(a.y), Math.round(b.x), Math.round(b.y));
	}

	public static int guiScale(Minecraft mc) {
		return (int) mc.getWindow().getGuiScale();
	}
}
