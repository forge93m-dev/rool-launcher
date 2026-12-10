package dev.rool.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/**
 * The shapes of the hat and the wings. The server only provides the picture painted on them, so a new
 * colour needs no new game version. Positions are in the player model's space: the neck is at the
 * origin, the head reaches 8 units up and the back is 2 units behind the middle.
 */
public final class CosmeticModels {
	private static Hat hat;
	private static Wings wings;

	private CosmeticModels() {}

	public static synchronized Hat hat() {
		if (hat == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			PartDefinition h = root.addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
			// the brim: a flat plate on top of the head, then the crown
			h.addOrReplaceChild("brim", CubeListBuilder.create().texOffs(0, 0).addBox(-5f, -9f, -5f, 10f, 1f, 10f), PartPose.ZERO);
			h.addOrReplaceChild("crown", CubeListBuilder.create().texOffs(0, 12).addBox(-3f, -15f, -3f, 6f, 6f, 6f), PartPose.ZERO);
			hat = new Hat(LayerDefinition.create(mesh, 64, 32).bakeRoot());
		}
		return hat;
	}

	public static synchronized Wings wings() {
		if (wings == null) {
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			// each wing hangs from a pivot on the back and swings out sideways
			root.addOrReplaceChild("right", CubeListBuilder.create().texOffs(0, 0).addBox(-12f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(-1f, 2f, 2.5f));
			root.addOrReplaceChild("left", CubeListBuilder.create().texOffs(0, 0).mirror().addBox(0f, -2f, 0f, 12f, 16f, 1f), PartPose.offset(1f, 2f, 2.5f));
			wings = new Wings(LayerDefinition.create(mesh, 64, 32).bakeRoot());
		}
		return wings;
	}

	public static final class Hat extends Model<AvatarRenderState> {
		private final ModelPart part;

		Hat(ModelPart root) {
			super(root, RenderTypes::entityCutout);
			this.part = root.getChild("hat");
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			// follows the head: its turn, its nod, and the drop when sneaking
			part.yRot = state.yRot * ((float) Math.PI / 180f);
			part.xRot = state.xRot * ((float) Math.PI / 180f);
			part.y = state.isCrouching ? 4.2f : 0f;
			part.z = state.isCrouching ? -1f : 0f;
		}
	}

	public static final class Wings extends Model<AvatarRenderState> {
		private final ModelPart left;
		private final ModelPart right;

		Wings(ModelPart root) {
			super(root, RenderTypes::entityCutout);
			this.left = root.getChild("left");
			this.right = root.getChild("right");
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			// A slow breath while standing still, wide quick beats in the air
			boolean air = state.isFallFlying || state.fallFlyingTimeInTicks > 0;
			float speed = air ? 0.55f : 0.09f;
			float amount = air ? 0.55f : 0.12f;
			float beat = (float) Math.sin(state.ageInTicks * speed) * amount;
			float spread = 0.5f + beat;
			float lean = state.isCrouching ? 0.5f : 0f; // the body tips forward when sneaking
			left.yRot = -spread;
			right.yRot = spread;
			left.zRot = 0.12f;
			right.zRot = -0.12f;
			left.xRot = lean;
			right.xRot = lean;
			left.y = right.y = state.isCrouching ? 5.2f : 2f;
			left.z = right.z = state.isCrouching ? 4f : 2.5f;
		}
	}
}
