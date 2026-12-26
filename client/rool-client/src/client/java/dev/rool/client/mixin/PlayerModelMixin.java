package dev.rool.client.mixin;

import dev.rool.client.CosmeticNamed;
import dev.rool.client.EmoteStore;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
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
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void roolclient$dance(AvatarRenderState state, CallbackInfo ci) {
		boolean dancing = state instanceof CosmeticNamed named && EmoteStore.emoteOf(named.roolclient$name()) != null;
		if (!dancing && !roolclient$hidden) {
			return;
		}
		roolclient$hidden = dancing;
		PlayerModel m = (PlayerModel) (Object) this;
		for (ModelPart part : new ModelPart[] {m.head, m.body, m.rightArm, m.leftArm, m.rightLeg, m.leftLeg}) {
			part.visible = !dancing;
		}
	}
}
