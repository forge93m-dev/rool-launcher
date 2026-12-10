package dev.rool.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Remembers where the player died, so the stuff can be found again. */
public final class Deaths {
	private static boolean wasDead;

	private Deaths() {}

	public static boolean has() {
		return RoolClient.config.flag("death.has", false);
	}

	public static int x() {
		return Math.round(RoolClient.config.number("death.x", 0f));
	}

	public static int y() {
		return Math.round(RoolClient.config.number("death.y", 0f));
	}

	public static int z() {
		return Math.round(RoolClient.config.number("death.z", 0f));
	}

	/** Overworld, Nether, End or the name of another dimension. */
	public static String world() {
		return RoolClient.config.flag("death.nether", false) ? "Nether" : RoolClient.config.flag("death.end", false) ? "End" : RoolClient.config.flag("death.other", false) ? "another world" : "Overworld";
	}

	public static void tick(Minecraft mc) {
		boolean dead = mc.player != null && (mc.player.isDeadOrDying() || mc.player.getHealth() <= 0f);
		if (dead && !wasDead) {
			record(mc);
		}
		wasDead = dead;
	}

	private static void record(Minecraft mc) {
		var p = mc.player;
		RoolClient.config.setNumber("death.x", (float) p.getX());
		RoolClient.config.setNumber("death.y", (float) p.getY());
		RoolClient.config.setNumber("death.z", (float) p.getZ());
		String dim = mc.level == null ? "" : mc.level.dimension().identifier().getPath();
		RoolClient.config.setFlag("death.has", true);
		RoolClient.config.setFlag("death.nether", dim.equals("the_nether"));
		RoolClient.config.setFlag("death.end", dim.equals("the_end"));
		RoolClient.config.setFlag("death.other", !dim.equals("overworld") && !dim.equals("the_nether") && !dim.equals("the_end"));
		RoolClient.config.save();
		if (RoolClient.config.flag("deathpoint.chat", true)) {
			Compat.chat(mc).addClientSystemMessage(Component.literal("You died at ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(x() + ", " + y() + ", " + z()).withStyle(ChatFormatting.RED, ChatFormatting.BOLD))
				.append(Component.literal(" (" + world() + ")").withStyle(ChatFormatting.GRAY)));
		}
	}
}
