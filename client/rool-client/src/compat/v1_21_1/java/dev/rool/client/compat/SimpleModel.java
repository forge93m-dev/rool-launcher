package dev.rool.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** A model with no animation of its own, used for the pictures of cosmetics in menus. */
public class SimpleModel extends Model {
	private final ModelPart root;

	public SimpleModel(ModelPart root, Function<ResourceLocation, RenderType> renderType) {
		super(renderType);
		this.root = root;
	}

	@Override
	public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
		root.render(pose, buffer, light, overlay, color);
	}
}
