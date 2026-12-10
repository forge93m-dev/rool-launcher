package dev.rool.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** A worn model that is posed from a {@link PlayerRenderState} (this version of the game has no such state of its own). */
public abstract class StateModel extends Model {
	protected final ModelPart root;

	protected StateModel(ModelPart root, Function<ResourceLocation, RenderType> renderType) {
		super(renderType);
		this.root = root;
	}

	public abstract void setupAnim(PlayerRenderState state);

	@Override
	public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
		root.render(pose, buffer, light, overlay, color);
	}
}
