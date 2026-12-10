package dev.rool.client.mixin;

import dev.rool.client.CapeStore;
import dev.rool.client.LocalSkin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class PlayerSkinMixin {
	/** Gives a player their Rool cosmetic cape when the server knows one for their name, and the local player the skin chosen in the Wardrobe. */
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void roolclient$cape(CallbackInfoReturnable<PlayerSkin> cir) {
		AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
		PlayerSkin skin = cir.getReturnValue();
		String name = self.getGameProfile().name();
		if (LocalSkin.active() && name.equals(Minecraft.getInstance().getUser().getName())) {
			skin = LocalSkin.skin(skin);
		}
		if (CapeStore.enabled()) {
			ClientAsset.Texture cape = CapeStore.capeFor(name);
			if (cape != null) {
				skin = new PlayerSkin(skin.body(), cape, skin.elytra(), skin.model(), skin.secure());
			}
		}
		if (skin != cir.getReturnValue()) {
			cir.setReturnValue(skin);
		}
	}
}
