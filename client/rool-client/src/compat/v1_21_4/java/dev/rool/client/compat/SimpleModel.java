package dev.rool.client.compat;

import java.util.function.Function;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** A model with no animation of its own, used for the pictures of cosmetics in menus. */
public class SimpleModel extends Model {
	public SimpleModel(ModelPart root, Function<ResourceLocation, RenderType> renderType) {
		super(root, renderType);
	}
}
