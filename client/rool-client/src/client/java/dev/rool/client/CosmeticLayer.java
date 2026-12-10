package dev.rool.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.ClientAsset;

/** Draws a player's Rool wings and hat. Does nothing for players without any. */
public final class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible || !CapeStore.enabled() || !(state instanceof CosmeticNamed named)) {
			return;
		}
		String name = named.roolclient$name();
		if (name == null) {
			return;
		}
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0f);
		String wingId = CapeStore.wornBy(name, "wings");
		ClientAsset.Texture wings = CapeStore.textureFor(wingId);
		if (wings != null) {
			var custom = custom(wingId);
			Compat.submitModel(collector, custom != null ? custom : CosmeticModels.wings(), state, poseStack, type(wingId, wings.texturePath()), light, overlay, state.outlineColor);
		}
		String extraId = CapeStore.wornBy(name, "extra");
		ClientAsset.Texture extra = CapeStore.textureFor(extraId);
		if (extra != null && CustomModels.has(extraId)) {
			Compat.submitModel(collector, rig(extraId), state, poseStack, type(extraId, extra.texturePath()), light, overlay, state.outlineColor);
		}
		String hatId = CapeStore.wornBy(name, "hat");
		ClientAsset.Texture hat = CapeStore.textureFor(hatId);
		if (hat != null) {
			var custom = custom(hatId);
			Compat.submitModel(collector, custom != null ? custom : CosmeticModels.hat(), state, poseStack, type(hatId, hat.texturePath()), light, overlay, state.outlineColor);
		}
	}

	/** Models with a group named glow are drawn at full brightness. */
	private static net.minecraft.client.renderer.rendertype.RenderType type(String id, net.minecraft.resources.Identifier texture) {
		return CustomModels.glows(id) ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.entityCutout(texture);
	}

	private static final java.util.Map<String, CustomModels.Rig> RIGS = new java.util.concurrent.ConcurrentHashMap<>();

	/** An item that follows body parts (arms, legs, head, body), made from the groups of its Blockbench model. */
	private static CustomModels.Rig rig(String id) {
		return RIGS.computeIfAbsent(id, CustomModels::buildRig);
	}

	private static final java.util.Map<String, CustomModels.Worn> CUSTOM = new java.util.concurrent.ConcurrentHashMap<>();

	/** The Blockbench model for this id as worn in the world, or null for the game's own shapes. */
	private static CustomModels.Worn custom(String id) {
		if (!CustomModels.has(id)) {
			return null;
		}
		return CUSTOM.computeIfAbsent(id, k -> new CustomModels.Worn(CustomModels.build(k), "head".equals(CustomModels.attach(k))));
	}
}
