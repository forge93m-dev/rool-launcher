package dev.rool.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.rool.client.compat.PlayerRenderState;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;

/** Draws a player's Rool wings and hat. Does nothing for players without any. */
public final class CosmeticLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
	public CosmeticLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent);
	}

	@Override
	public void render(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
		if (player.isInvisible() || !CapeStore.enabled()) {
			return;
		}
		String name = player.getGameProfile().getName();
		PlayerRenderState state = new PlayerRenderState();
		state.entity = player;
		state.parent = getParentModel();
		state.isCrouching = player.isCrouching();
		state.isFallFlying = player.isFallFlying();
		state.fallFlyingTimeInTicks = player.getFallFlyingTicks();
		state.ageInTicks = ageInTicks;
		state.yRot = netHeadYaw;
		state.xRot = headPitch;
		int overlay = LivingEntityRenderer.getOverlayCoords(player, 0f);
		String wingId = CapeStore.wornBy(name, "wings");
		ResourceLocation wings = CapeStore.textureFor(wingId);
		if (wings != null) {
			var custom = custom(wingId);
			Compat.submitModel(buffers, custom != null ? custom : CosmeticModels.wings(), state, poseStack, type(wingId, wings), light, overlay, 0);
		}
		String extraId = CapeStore.wornBy(name, "extra");
		ResourceLocation extra = CapeStore.textureFor(extraId);
		if (extra != null && CustomModels.has(extraId)) {
			Compat.submitModel(buffers, rig(extraId), state, poseStack, type(extraId, extra), light, overlay, 0);
		}
		String hatId = CapeStore.wornBy(name, "hat");
		ResourceLocation hat = CapeStore.textureFor(hatId);
		if (hat != null) {
			var custom = custom(hatId);
			Compat.submitModel(buffers, custom != null ? custom : CosmeticModels.hat(), state, poseStack, type(hatId, hat), light, overlay, 0);
		}
	}

	/** Models with a group named glow are drawn at full brightness. */
	private static RenderType type(String id, ResourceLocation texture) {
		return CustomModels.glows(id) ? RenderType.entityTranslucentEmissive(texture) : RenderType.entityCutout(texture);
	}

	private static final java.util.Map<String, CustomModels.Rig> RIGS = new java.util.concurrent.ConcurrentHashMap<>();

	private static CustomModels.Rig rig(String id) {
		return RIGS.computeIfAbsent(id, CustomModels::buildRig);
	}

	private static final java.util.Map<String, CustomModels.Worn> CUSTOM = new java.util.concurrent.ConcurrentHashMap<>();

	private static CustomModels.Worn custom(String id) {
		if (!CustomModels.has(id)) {
			return null;
		}
		return CUSTOM.computeIfAbsent(id, k -> new CustomModels.Worn(CustomModels.build(k), "head".equals(CustomModels.attach(k))));
	}
}
