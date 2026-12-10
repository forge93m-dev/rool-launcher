package dev.rool.client.mixin;

import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;

/** Nothing to do on this version: worn models read the player directly. */
@Mixin(PlayerRenderer.class)
public abstract class AvatarRenderStateMixin {
}
