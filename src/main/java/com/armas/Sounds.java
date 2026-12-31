package com.armas;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/** Sonidos propios, generados con tools/gen_sounds.py. */
public final class Sounds {
	private static final Map<String, SoundEvent> ALL = new HashMap<>();

	static void register() {
		for (String n : new String[] {"shot_ar", "shot_smg", "shot_pistol", "shot_dmr", "shot_sr", "shot_sg", "shot_lmg", "shot_silenced", "mag_out", "mag_in", "empty", "bolt", "engine", "plane", "whistle1", "whistle2", "whistle3"})
			ALL.put(n, Registry.register(BuiltInRegistries.SOUND_EVENT, Armas.id(n), SoundEvent.createVariableRangeEvent(Armas.id(n))));
	}

	public static SoundEvent get(String name) { return ALL.get(name); }
}
