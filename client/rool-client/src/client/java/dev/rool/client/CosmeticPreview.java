package dev.rool.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Real 3D models of the cosmetics for menus: each item on its own, and the player wearing them. The shapes are the
 * same ones the game draws on players (hat, wings, cape), built here without the live-animation parts so a menu can
 * show them standing still or rocking gently.
 */
public final class CosmeticPreview {
	/** How far the single-item models are lowered into the middle of their card, in model units. */
	private static final float ITEM_DY = Float.parseFloat(System.getProperty("roolclient.itemdy", "6"));
	private static Model.Simple capeAlone;
	private static Model.Simple wingsAlone;
	private static ModelPart wingAloneLeft;
	private static ModelPart wingAloneRight;
	private static Model.Simple hat;
	/** The same hat moved down to the middle of its own box, so it can be shown alone. */
	private static Model.Simple hatAlone;
	private static Model.Simple wings;
	private static Model.Simple cape;
	private static Model.Simple playerWide;
	private static Model.Simple playerSlim;
	private static ModelPart wingLeft;
	private static ModelPart wingRight;

	private CosmeticPreview() {}

	private static synchronized void ensure() {
		if (hat != null) {
			return;
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition h = root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
			h.addOrReplaceChild("brim", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, -9f, -5f, 10f, 1f, 10f), PartPose.ZERO);
			h.addOrReplaceChild("crown", CubeListBuilder.create().texOffs(0, 12).addBox(-3f, -15f, -3f, 6f, 6f, 6f), PartPose.ZERO);
			hat = new Model.Simple(LayerDefinition.create(mesh, 64, 32).bakeRoot(), RenderTypes::entityCutout);
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition h = root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.offset(0f, 14f + 11.5f, 0f));
			h.addOrReplaceChild("brim", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, -9f, -5f, 10f, 1f, 10f), PartPose.ZERO);
			h.addOrReplaceChild("crown", CubeListBuilder.create().texOffs(0, 12).addBox(-3f, -15f, -3f, 6f, 6f, 6f), PartPose.ZERO);
			hatAlone = new Model.Simple(LayerDefinition.create(mesh, 64, 32).bakeRoot(), RenderTypes::entityCutout);
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			root.addOrReplaceChild("right", CubeListBuilder.create().texOffs(0, 0).addBox(-12f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(-1f, 2f, 2.5f));
			root.addOrReplaceChild("left", CubeListBuilder.create().texOffs(0, 0).mirror().addBox(0f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(1f, 2f, 2.5f));
			ModelPart r = LayerDefinition.create(mesh, 64, 32).bakeRoot();
			wingLeft = r.getChild("left");
			wingRight = r.getChild("right");
			wings = new Model.Simple(r, RenderTypes::entityCutout);
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			// turned half way round so the cape's outer picture faces backwards
			root.addOrReplaceChild("cape", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, 0f, -1f, 10f, 16f, 1f), PartPose.offsetAndRotation(0f, 0f, 3f, 0.08f, (float) Math.PI, 0f));
			cape = new Model.Simple(LayerDefinition.create(mesh, 64, 32).bakeRoot(), RenderTypes::entityCutout);
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			root.addOrReplaceChild("cape", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, 0f, -1f, 10f, 16f, 1f), PartPose.offsetAndRotation(0f, ITEM_DY, 0f, 0.08f, (float) Math.PI, 0f));
			capeAlone = new Model.Simple(LayerDefinition.create(mesh, 64, 32).bakeRoot(), RenderTypes::entityCutout);
		}
		{
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			root.addOrReplaceChild("right", CubeListBuilder.create().texOffs(0, 0).addBox(-12f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(-1f, ITEM_DY, 0f));
			root.addOrReplaceChild("left", CubeListBuilder.create().texOffs(0, 0).mirror().addBox(0f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(1f, ITEM_DY, 0f));
			ModelPart r = LayerDefinition.create(mesh, 64, 32).bakeRoot();
			wingAloneLeft = r.getChild("left");
			wingAloneRight = r.getChild("right");
			wingsAlone = new Model.Simple(r, RenderTypes::entityCutout);
		}
		var models = Minecraft.getInstance().getEntityModels();
		playerWide = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER), RenderTypes::entityTranslucent);
		playerSlim = new Model.Simple(models.bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityTranslucent);
	}

	private static float seconds() {
		return (System.nanoTime() / 1_000_000L) / 1000f;
	}

	private static void flap(float t, boolean still) {
		float beat = still ? 0f : (float) Math.sin(t * 2.2f) * 0.12f;
		wingLeft.yRot = -(0.5f + beat);
		wingRight.yRot = 0.5f + beat;
		wingLeft.zRot = 0.12f;
		wingRight.zRot = -0.12f;
	}

	/** One cosmetic on its own, standing in the box and rocking a little. */
	private static void hatItem(GuiGraphicsExtractor g, Model.Simple model, Identifier texture, float scale, float yaw, int x0, int y0, int x1, int y1) {
		Compat.skin(g, model, texture, scale, -10f, yaw, -1.0625f, x0, y0, x1, y1);
	}

	private static final java.util.Map<String, Model.Simple> ALONE = new java.util.HashMap<>();
	private static final java.util.Map<String, Model.Simple> AT_REST = new java.util.HashMap<>();
	private static final java.util.Map<String, ModelPart> INNER = new java.util.HashMap<>();

	/** A Blockbench model on its own: moved so its middle is the middle of the card, and the largest side fits. */
	private static Model.Simple aloneModel(String id) {
		Model.Simple model = aloneBuilt(id);
		CustomModels.animate(INNER.get("a:" + id), seconds());
		return model;
	}

	private static Model.Simple aloneBuilt(String id) {
		return ALONE.computeIfAbsent(id, k -> {
			float[] b = CustomModels.bounds(k);
			ModelPart inner = CustomModels.build(k);
			INNER.put("a:" + k, inner);
			ModelPart wrap = new ModelPart(java.util.List.of(), java.util.Map.of("m", inner));
			// the card's middle is 14 units below the model's origin; the model is moved there and turned about its own middle
			inner.x = -(b[0] + b[3]) / 2f;
			inner.y = 14f - (b[1] + b[4]) / 2f;
			inner.z = -(b[2] + b[5]) / 2f;
			return new Model.Simple(wrap, RenderTypes::entityCutout);
		});
	}

	/** A Blockbench model where it sits on a player, standing still. */
	private static Model.Simple restModel(String id) {
		Model.Simple model = AT_REST.computeIfAbsent(id, k -> {
			ModelPart inner = CustomModels.build(k);
			INNER.put("r:" + k, inner);
			return new Model.Simple(new ModelPart(java.util.List.of(), java.util.Map.of("m", inner)), RenderTypes::entityCutout);
		});
		CustomModels.animate(INNER.get("r:" + id), seconds());
		return model;
	}

	/** One cosmetic on its own; models made in Blockbench are found by their id. */
	/** The picture of the player's own skin. */
	public static Identifier skinTexture() {
		PlayerSkin skin = LocalSkin.current();
		ClientAsset.Texture bodyTexture = skin.body();
		return bodyTexture.texturePath();
	}

	public static void item(GuiGraphicsExtractor g, String type, String id, Identifier texture, int x0, int y0, int x1, int y1, float menuScale) {
		if (CustomModels.has(id)) {
			ensure();
			float[] b = CustomModels.bounds(id);
			float extent = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2])) * 1.25f;
			float h = Math.min(y1 - y0, (x1 - x0) * 0.9f);
			float rock = (float) Math.sin(seconds() * 1.1f) * 28f;
			Compat.skin(g, aloneModel(id), texture, h * 16f / Math.max(4f, extent) * menuScale, -12f, 25f + rock, -1.0625f, x0, y0, x1, y1);
			return;
		}
		item(g, type, texture, x0, y0, x1, y1, menuScale);
	}

	public static void item(GuiGraphicsExtractor g, String type, Identifier texture, int x0, int y0, int x1, int y1, float menuScale) {
		ensure();
		float t = seconds();
		int h = y1 - y0;
		float rock = (float) Math.sin(t * 1.1f) * 28f;
		switch (type) {
			case "hat" -> hatItem(g, hatAlone, texture, h * 0.95f * menuScale, 20f + rock * 1.3f, x0, y0, x1, y1);
			case "wings" -> {
				float beat = (float) Math.sin(t * 2.2f) * 0.12f;
				wingAloneLeft.yRot = -(0.5f + beat);
				wingAloneRight.yRot = 0.5f + beat;
				wingAloneLeft.zRot = 0.12f;
				wingAloneRight.zRot = -0.12f;
				Compat.skin(g, wingsAlone, texture, h * 0.62f * menuScale, -6f, 180f + rock * 0.8f, -1.0625f, x0, y0, x1, y1);
			}
			default -> Compat.skin(g, capeAlone, texture, h * 0.8f * menuScale, -6f, 180f + rock, -1.0625f, x0, y0, x1, y1);
		}
	}

	/**
	 * The player in their current skin wearing what they wear, with one cosmetic swapped in while the mouse is over it.
	 * Capes and wings are shown from the back, hats from the front, so the layers never need to cross.
	 */
	public static void outfit(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, String hoverType, String hoverId, float menuScale) {
		ensure();
		float t = seconds();
		PlayerSkin skin = LocalSkin.current();
		Model.Simple body = skin.model() == PlayerModelType.SLIM ? playerSlim : playerWide;
		String name = Minecraft.getInstance().getUser().getName();
		// Only the hovered item is tried on, so a cape and wings never draw over each other. A worn hat stays when a
		// cape or wings are tried on: seen from behind it does not cross them.
		String capeId = "cape".equals(hoverType) ? hoverId : null;
		String wingId = "wings".equals(hoverType) ? hoverId : null;
		String hatId = "hat".equals(hoverType) ? hoverId : CapeStore.wornBy(name, "hat");
		String extraId = "extra".equals(hoverType) ? hoverId : null;
		boolean front = "hat".equals(hoverType) || extraId != null || (capeId == null && wingId == null);
		float rock = (float) Math.sin(t * 1.1f) * 25f;
		float yaw = front ? 15f + rock : 180f + rock;
		// the box also has to hold a hat standing above the head, so the player is a little smaller and lower
		float scale = 0.95f * (y1 - y0) / 2.6f * menuScale;
		float pivot = -1.28f;
		ClientAsset.Texture bodyTexture = skin.body();
		Compat.skin(g, body, bodyTexture.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
		if (wingId != null) {
			var tex = CapeStore.textureFor(wingId);
			if (tex != null) {
				if (CustomModels.has(wingId)) {
					Compat.skin(g, restModel(wingId), tex.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
				} else {
					flap(t, false);
					Compat.skin(g, wings, tex.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
				}
			}
		}
		if (capeId != null) {
			var tex = CapeStore.textureFor(capeId);
			if (tex != null) {
				Compat.skin(g, cape, tex.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
			}
		}
		if (extraId != null && CustomModels.has(extraId)) {
			var tex = CapeStore.textureFor(extraId);
			if (tex != null) {
				Compat.skin(g, restModel(extraId), tex.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
			}
		}
		if (hatId != null) {
			var tex = CapeStore.textureFor(hatId);
			if (tex != null) {
				Compat.skin(g, CustomModels.has(hatId) ? restModel(hatId) : hat, tex.texturePath(), scale, -5f, yaw, pivot, x0, y0, x1, y1);
			}
		}
	}
}
