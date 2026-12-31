package com.armas.client;

import com.armas.Stance;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/** Movimiento suave al inclinarse, propio y de los demás. */
public final class Lean {
	private static final Map<UUID, float[]> NOW = new HashMap<>();
	static void clear() { NOW.clear(); Stance.SEEN.clear(); Stance.myLean = 0; }
	static void tick(Minecraft mc) {
		if (mc.level == null) return;
		for (Player p : mc.level.players()) {
			float want = Stance.lean(p); float[] v = NOW.get(p.getUUID());
			if (v == null) { if (want == 0) continue; NOW.put(p.getUUID(), v = new float[2]); }
			v[0] = v[1]; v[1] += Math.clamp(want - v[1], -.28f, .28f);
			if (want == 0 && v[0] == 0 && v[1] == 0) NOW.remove(p.getUUID());
		}
	}
	public static float amount(UUID who, float pt) { float[] v = NOW.get(who); return v == null ? 0 : v[0] + (v[1] - v[0]) * pt; }
}
