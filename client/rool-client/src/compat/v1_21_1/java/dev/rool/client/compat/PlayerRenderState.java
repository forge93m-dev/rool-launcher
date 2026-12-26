package dev.rool.client.compat;

import net.minecraft.client.model.EntityModel;
import net.minecraft.world.entity.LivingEntity;

/** The few facts about a player that worn models need, filled in from the entity right before drawing. */
public final class PlayerRenderState implements dev.rool.client.CosmeticNamed {
	@Override
	public String roolclient$name() {
		return entity instanceof net.minecraft.client.player.AbstractClientPlayer player ? player.getGameProfile().getName() : null;
	}

	@Override
	public void roolclient$setName(String name) {
		// the name comes from the entity
	}
	public boolean isInvisible;
	public boolean isCrouching;
	public boolean isFallFlying;
	public int fallFlyingTimeInTicks;
	public float ageInTicks;
	public float yRot;
	public float xRot;
	/** The player's own model, already posed for this frame. */
	public EntityModel<?> parent;
	public LivingEntity entity;
}
