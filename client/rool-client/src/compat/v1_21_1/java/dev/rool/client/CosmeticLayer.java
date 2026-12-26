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
		EmoteStore.Emote emote = EmoteStore.emoteOf(name);
		if (emote != null) {
			boolean slim = player.getSkin().model().name().equals("SLIM");
			EmoteModel dancer = EmoteModel.of(emote, slim);
			Compat.submitModel(buffers, dancer, state, poseStack, RenderType.entityTranslucent(player.getSkin().texture()), light, overlay, 0);
			LimbMesh mesh = LimbMesh.of(emote, EmoteStore.elapsed(name), slim);
			Compat.submitQuads(buffers, poseStack, RenderType.entityTranslucent(player.getSkin().texture()), (pose, out) -> mesh.draw(pose, out, light, overlay));
			worn(poseStack, buffers, light, overlay, state, emote, name, "hat");
			worn(poseStack, buffers, light, overlay, state, emote, name, "wings");
			worn(poseStack, buffers, light, overlay, state, emote, name, "face");
			clothes(poseStack, buffers, light, overlay, state, name);
			extra(poseStack, buffers, light, overlay, state, name);
			return;
		}
		String wingId = CapeStore.wornBy(name, "wings");
		ResourceLocation wings = CapeStore.textureFor(wingId);
		if (wings != null) {
			var custom = custom(wingId);
			Compat.submitModel(buffers, custom != null ? custom : CosmeticModels.wings(), state, poseStack, type(wingId, wings), light, overlay, 0);
		}
		clothes(poseStack, buffers, light, overlay, state, name);
		String faceId = CapeStore.wornBy(name, "face");
		ResourceLocation face = CapeStore.textureFor(faceId);
		var mask = face == null ? null : custom(faceId);
		if (mask != null) {
			Compat.submitModel(buffers, mask, state, poseStack, type(faceId, face), light, overlay, 0);
		}
		extra(poseStack, buffers, light, overlay, state, name);
		String hatId = CapeStore.wornBy(name, "hat");
		ResourceLocation hat = CapeStore.textureFor(hatId);
		if (hat != null) {
			var custom = custom(hatId);
			Compat.submitModel(buffers, custom != null ? custom : CosmeticModels.hat(), state, poseStack, type(hatId, hat), light, overlay, 0);
		}
	}

	/** A hat or something on the back goes along with the dancing head or body. */
	private static void worn(PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, PlayerRenderState state, EmoteStore.Emote emote, String name, String slot) {
		String id = CapeStore.wornBy(name, slot);
		ResourceLocation texture = CapeStore.textureFor(id);
		var model = texture == null ? null : custom(id);
		if (model == null) {
			return;
		}
		boolean head = "head".equals(CustomModels.attach(id));
		float[] at = new float[7];
		emote.sampleWorn(EmoteStore.elapsed(name), id, head, at);
		poseStack.pushPose();
		poseStack.translate(at[0] / 16f, at[1] / 16f, at[2] / 16f);
		poseStack.mulPose(new org.joml.Matrix4f().rotation(new org.joml.Quaternionf(at[3], at[4], at[5], at[6])));
		if (head) {
			poseStack.scale(emote.headScale, emote.headScale, emote.headScale);
		}
		Compat.submitModel(buffers, model, state, poseStack, type(id, texture), light, overlay, 0);
		poseStack.popPose();
	}

	/** What is worn on the body, the hands and the feet: it follows the arms and legs, also during an emote. */
	private static void clothes(PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, PlayerRenderState state, String name) {
		for (String slot : new String[] {"body", "hands", "feet"}) {
			String id = CapeStore.wornBy(name, slot);
			ResourceLocation texture = CapeStore.textureFor(id);
			if (texture != null && CustomModels.has(id)) {
				Compat.submitModel(buffers, rig(id), state, poseStack, type(id, texture), light, overlay, 0);
			}
		}
	}

	/** What sits on the shoulder or goes around the player, also during an emote. */
	private static void extra(PoseStack poseStack, MultiBufferSource buffers, int light, int overlay, PlayerRenderState state, String name) {
		String extraId = CapeStore.wornBy(name, "extra");
		ResourceLocation extra = CapeStore.textureFor(extraId);
		if (extra != null && CustomModels.has(extraId)) {
			Compat.submitModel(buffers, rig(extraId), state, poseStack, type(extraId, extra), light, overlay, 0);
			if (CustomModels.isDragon(extraId) && CustomModels.burning(name, state.ageInTicks / 20f)) {
				var flames = FLAMES.computeIfAbsent(extraId, k -> CustomModels.buildRig(k, true));
				Compat.submitModel(buffers, flames, state, poseStack, RenderType.entityTranslucentEmissive(extra), 0xF000F0, overlay, 0);
			}
		}
	}

	/** Models with a group named glow are drawn at full brightness. */
	private static RenderType type(String id, ResourceLocation texture) {
		return CustomModels.glows(id) ? RenderType.entityTranslucentEmissive(texture) : RenderType.entityCutout(texture);
	}

	private static final java.util.Map<String, CustomModels.Rig> FLAMES = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<String, CustomModels.Rig> RIGS = new java.util.concurrent.ConcurrentHashMap<>();

	private static CustomModels.Rig rig(String id) {
		return RIGS.computeIfAbsent(id, CustomModels::buildRig);
	}

	private static final java.util.Map<String, CustomModels.Worn> CUSTOM = new java.util.concurrent.ConcurrentHashMap<>();

	private static CustomModels.Worn custom(String id) {
		if (!CustomModels.has(id)) {
			return null;
		}
		return CUSTOM.computeIfAbsent(id, k -> new CustomModels.Worn(k, CustomModels.build(k), "head".equals(CustomModels.attach(k))));
	}
}
