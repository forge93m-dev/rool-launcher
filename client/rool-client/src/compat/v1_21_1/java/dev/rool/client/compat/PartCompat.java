package dev.rool.client.compat;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;

public final class PartCompat {
	private PartCompat() {}

	/** Starting position, turn and size of a part (this version's pose has no size, the part itself does). */
	public static void pose(ModelPart part, float x, float y, float z, float rx, float ry, float rz, float sx, float sy, float sz) {
		part.setInitialPose(PartPose.offsetAndRotation(x, y, z, rx, ry, rz));
		SCALES.put(part, new float[] {sx, sy, sz});
		reapply(part);
	}

	private static final java.util.Map<ModelPart, float[]> SCALES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	/** Loading a pose sets the size back to 1 in this version, so a part's size is put back afterwards. */
	public static void reapply(ModelPart part) {
		float[] k = SCALES.get(part);
		if (k != null) {
			part.xScale = k[0];
			part.yScale = k[1];
			part.zScale = k[2];
		}
	}
}
