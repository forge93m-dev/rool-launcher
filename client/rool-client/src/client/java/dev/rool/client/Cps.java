package dev.rool.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.Deque;

/** Counts left and right clicks over the last second. Fed by a mixin on KeyMapping.click. */
public final class Cps {
	private static final Deque<Long> LEFT = new ArrayDeque<>();
	private static final Deque<Long> RIGHT = new ArrayDeque<>();

	private Cps() {}

	public static void onKeyClick(InputConstants.Key key) {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.options == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (key.equals(KeyMappingHelper.getBoundKeyOf(mc.options.keyAttack))) {
			LEFT.addLast(now);
			PlayStats.clicked();
		} else if (key.equals(KeyMappingHelper.getBoundKeyOf(mc.options.keyUse))) {
			RIGHT.addLast(now);
			PlayStats.clicked();
		}
	}

	public static int left() {
		return count(LEFT);
	}

	public static int right() {
		return count(RIGHT);
	}

	private static int count(Deque<Long> clicks) {
		long cutoff = System.currentTimeMillis() - 1000;
		while (!clicks.isEmpty() && clicks.peekFirst() < cutoff) {
			clicks.pollFirst();
		}
		return clicks.size();
	}
}
