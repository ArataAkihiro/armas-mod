package com.armas;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/** Sonidos propios: las armas salen de grabaciones reales con tools/process_sounds.py y el resto de tools/gen_sounds.py. */
public final class Sounds {
	private static final Map<String, SoundEvent> ALL = new HashMap<>();

	static void register() {
		for (String n : new String[] {"shot_ar", "shot_ak", "shot_smg", "shot_pistol", "shot_heavy", "shot_dmr", "shot_sr", "shot_sg", "shot_lmg", "shot_silenced", "far_ar", "far_ak", "far_smg", "far_pistol", "far_heavy", "far_dmr", "far_sr", "far_sg", "far_lmg", "tail_in", "tail_out", "rack", "pump", "shell", "casing", "mag_out", "mag_in", "empty", "bolt", "engine", "plane", "whistle1", "whistle2", "whistle3"})
			ALL.put(n, Registry.register(BuiltInRegistries.SOUND_EVENT, Armas.id(n), SoundEvent.createVariableRangeEvent(Armas.id(n))));
	}

	/** Grabación que le va a cada arma. */
	public static String shot(GunStats g, boolean silenced) { return silenced ? "shot_silenced" : "shot_" + (g.cls().equals("ar") && g.ammo().equals("762") ? "ak" : g.cls().equals("pistol") && !g.ammo().equals("9") ? "heavy" : g.cls()); }
	/** Con techo cerca el disparo retumba. */
	public static boolean indoors(net.minecraft.world.entity.Entity e) { var a = e.getEyePosition(); return e.level().clip(new net.minecraft.world.level.ClipContext(a, a.add(0, 9, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, e)).getType() != net.minecraft.world.phys.HitResult.Type.MISS; }
	public static SoundEvent get(String name) { return ALL.get(name); }
}
