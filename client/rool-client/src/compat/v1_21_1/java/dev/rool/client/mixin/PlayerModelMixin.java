package dev.rool.client.mixin;

import dev.rool.client.EmoteStore;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	@Unique
	private boolean roolclient$hidden;

	/** While a player dances the ordinary body is not drawn; the dancing one (EmoteModel) takes its place. */
	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void roolclient$dance(LivingEntity entity, float limbSwing, float limbSwingAmount, float age, float yaw, float pitch, CallbackInfo ci) {
		boolean dancing = entity instanceof AbstractClientPlayer player && EmoteStore.emoteOf(player.getGameProfile().getName()) != null;
		if (!dancing && !roolclient$hidden) {
			return;
		}
		roolclient$hidden = dancing;
		PlayerModel<?> m = (PlayerModel<?>) (Object) this;
		// (on this version sleeves, jacket and trousers are not children of the limbs)
		for (ModelPart part : new ModelPart[] {m.head, m.hat, m.body, m.jacket, m.rightArm, m.rightSleeve, m.leftArm, m.leftSleeve,
				m.rightLeg, m.rightPants, m.leftLeg, m.leftPants}) {
			part.visible = !dancing;
		}
	}
}
