package com.armas;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/** Cuentas de la partida para el resumen final. */
public final class Stats {
	public static final int KILLS = 0, DEATHS = 1, SHOTS = 2, HITS = 3, HEADS = 4, DAMAGE = 5;
	private static final Map<UUID, int[]> ALL = new HashMap<>();
	public static int[] of(ServerPlayer p) { return ALL.computeIfAbsent(p.getUUID(), k -> new int[6]); }
	public static void add(ServerPlayer p, int what, int n) { of(p)[what] += n; }
	public static void clear() { ALL.clear(); }
}
