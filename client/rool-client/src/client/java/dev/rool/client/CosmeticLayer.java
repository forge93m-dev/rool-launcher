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
		EmoteStore.Emote emote = EmoteStore.emoteOf(name);
		if (emote != null) {
			boolean slim = state.skin.model().name().equals("SLIM");
			EmoteModel dancer = EmoteModel.of(emote, slim);
			Compat.submitModel(collector, dancer, state, poseStack, RenderTypes.entityTranslucent(state.skin.body().texturePath()), light, overlay, state.outlineColor);
			LimbMesh mesh = LimbMesh.of(emote, EmoteStore.elapsed(name), slim);
			Compat.submitQuads(collector, poseStack, RenderTypes.entityTranslucent(state.skin.body().texturePath()), (pose, out) -> mesh.draw(pose, out, light, overlay));
			// a hat or something on the back goes along with the dancing head or body
			worn(poseStack, collector, light, overlay, state, emote, name, "hat");
			worn(poseStack, collector, light, overlay, state, emote, name, "wings");
			worn(poseStack, collector, light, overlay, state, emote, name, "face");
			clothes(poseStack, collector, light, overlay, state, name);
			extra(poseStack, collector, light, overlay, state, name);
			return;
		}
		String wingId = CapeStore.wornBy(name, "wings");
		ClientAsset.Texture wings = CapeStore.textureFor(wingId);
		if (wings != null) {
			var custom = custom(wingId);
			Compat.submitModel(collector, custom != null ? custom : CosmeticModels.wings(), state, poseStack, type(wingId, wings.texturePath()), light, overlay, state.outlineColor);
		}
		clothes(poseStack, collector, light, overlay, state, name);
		String faceId = CapeStore.wornBy(name, "face");
		ClientAsset.Texture face = CapeStore.textureFor(faceId);
		var mask = face == null ? null : custom(faceId);
		if (mask != null) {
			Compat.submitModel(collector, mask, state, poseStack, type(faceId, face.texturePath()), light, overlay, state.outlineColor);
		}
		extra(poseStack, collector, light, overlay, state, name);
		String hatId = CapeStore.wornBy(name, "hat");
		ClientAsset.Texture hat = CapeStore.textureFor(hatId);
		if (hat != null) {
			var custom = custom(hatId);
			Compat.submitModel(collector, custom != null ? custom : CosmeticModels.hat(), state, poseStack, type(hatId, hat.texturePath()), light, overlay, state.outlineColor);
		}
	}

	private static void worn(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, AvatarRenderState state, EmoteStore.Emote emote, String name, String slot) {
		String id = CapeStore.wornBy(name, slot);
		ClientAsset.Texture texture = CapeStore.textureFor(id);
		var model = texture == null ? null : custom(id);
		if (model == null) {
			return;
		}
		float[] at = new float[7];
		emote.sampleWorn(EmoteStore.elapsed(name), id, "head".equals(CustomModels.attach(id)), at);
		poseStack.pushPose();
		poseStack.translate(at[0] / 16f, at[1] / 16f, at[2] / 16f);
		poseStack.mulPose(new org.joml.Matrix4f().rotation(new org.joml.Quaternionf(at[3], at[4], at[5], at[6])));
		if ("head".equals(CustomModels.attach(id))) {
			poseStack.scale(emote.headScale, emote.headScale, emote.headScale);
		}
		Compat.submitModel(collector, model, state, poseStack, type(id, texture.texturePath()), light, overlay, state.outlineColor);
		poseStack.popPose();
	}

	/** What is worn on the body, the hands and the feet: it follows the arms and legs, also during an emote. */
	private static void clothes(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, AvatarRenderState state, String name) {
		for (String slot : new String[] {"body", "hands", "feet"}) {
			String id = CapeStore.wornBy(name, slot);
			ClientAsset.Texture texture = CapeStore.textureFor(id);
			if (texture != null && CustomModels.has(id)) {
				Compat.submitModel(collector, rig(id), state, poseStack, type(id, texture.texturePath()), light, overlay, state.outlineColor);
			}
		}
	}

	/** What sits on the shoulder or goes around the player, also during an emote. */
	private static void extra(PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, AvatarRenderState state, String name) {
		String extraId = CapeStore.wornBy(name, "extra");
		ClientAsset.Texture extra = CapeStore.textureFor(extraId);
		if (extra != null && CustomModels.has(extraId)) {
			Compat.submitModel(collector, rig(extraId), state, poseStack, type(extraId, extra.texturePath()), light, overlay, state.outlineColor);
			if (CustomModels.isDragon(extraId) && CustomModels.burning(name, state.ageInTicks / 20f)) {
				var flames = FLAMES.computeIfAbsent(extraId, k -> CustomModels.buildRig(k, true));
				Compat.submitModel(collector, flames, state, poseStack, RenderTypes.entityTranslucentEmissive(extra.texturePath()), 0xF000F0, overlay, state.outlineColor);
			}
		}
	}

	/** Models with a group named glow are drawn at full brightness. */
	private static net.minecraft.client.renderer.rendertype.RenderType type(String id, net.minecraft.resources.Identifier texture) {
		return CustomModels.glows(id) ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.entityCutout(texture);
	}

	private static final java.util.Map<String, CustomModels.Rig> FLAMES = new java.util.concurrent.ConcurrentHashMap<>();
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
		return CUSTOM.computeIfAbsent(id, k -> new CustomModels.Worn(k, CustomModels.build(k), "head".equals(CustomModels.attach(k))));
	}
}
