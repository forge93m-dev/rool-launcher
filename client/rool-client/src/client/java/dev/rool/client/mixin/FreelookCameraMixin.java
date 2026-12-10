package dev.rool.client.mixin;

import dev.rool.client.Freelook;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Camera.class)
public class FreelookCameraMixin {
	/** While freelook is held the camera is turned away from the player by the stored offset. */
	@ModifyArgs(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FF)V"))
	private void roolclient$freelook(Args args) {
		if (Freelook.active()) {
			args.set(0, (float) args.get(0) + Freelook.yaw());
			args.set(1, (float) args.get(1) + Freelook.pitch());
		}
	}
}
