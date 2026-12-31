package com.armas.client;

import com.armas.Sounds;
import com.armas.Vehicle;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** Motor en marcha: sube de tono con la velocidad. */
final class Engine extends AbstractTickableSoundInstance {
	private static final Map<Integer, Engine> ALL = new HashMap<>();
	private final Vehicle v;
	private Engine(Vehicle v) { super(Sounds.get(v.plane() ? "plane" : "engine"), SoundSource.PLAYERS, RandomSource.create()); this.v = v; looping = true; delay = 0; tick(); }
	private static boolean on(Vehicle v) { return !v.isRemoved() && (v.plane() || v.getControllingPassenger() != null); }
	static void tickAll(Minecraft mc) {
		ALL.values().removeIf(Engine::isStopped);
		if (mc.level == null) { ALL.clear(); return; }
		for (var e : mc.level.entitiesForRendering()) if (e instanceof Vehicle v && on(v) && !ALL.containsKey(v.getId())) { Engine s = new Engine(v); ALL.put(v.getId(), s); mc.getSoundManager().play(s); }
	}
	static void clear() { ALL.clear(); }
	@Override public void tick() {
		if (!on(v)) { stop(); return; }
		x = v.getX(); y = v.getY(); z = v.getZ();
		float k = v.plane() ? .5f : (float) Math.min(1, v.pace());
		volume = v.plane() ? 3 : .9f + k * 1.4f; pitch = (v.kind.id().equals("moto") ? 1.25f : v.kind.id().equals("barca") ? .8f : .9f) + (v.plane() ? 0 : k * .8f);
	}
}
