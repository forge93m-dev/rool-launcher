package dev.rool.client.mixin;

import dev.rool.client.Freelook;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class FreelookTurnMixin {
	/** While freelook is held the mouse turns the camera and leaves the player's own direction alone. */
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void roolclient$freelookTurn(double dx, double dy, CallbackInfo ci) {
		if (Freelook.active() && (Object) this instanceof LocalPlayer player) {
			Freelook.turn(dx, dy, player.getXRot());
			ci.cancel();
		}
	}
}
