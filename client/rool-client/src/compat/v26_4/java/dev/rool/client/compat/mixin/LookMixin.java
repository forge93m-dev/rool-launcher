package dev.rool.client.compat.mixin;

import dev.rool.client.Look;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameRenderer.class)
public class LookMixin {
	/**
	 * The game asks for its post effects twice a frame: once with the effects of the world (spectating a creeper ...)
	 * and once with the empty list, which clears them. Rool Look is added to the first one.
	 */
	@ModifyVariable(method = "preparePostEffects", at = @At("HEAD"), argsOnly = true)
	private List<Identifier> roolclient$look(List<Identifier> requested) {
		if (requested == Collections.<Identifier>emptyList()) {
			return requested;
		}
		Identifier look = Look.effect();
		if (look == null) {
			return requested;
		}
		List<Identifier> all = new ArrayList<>(requested);
		all.add(look);
		return all;
	}
}
