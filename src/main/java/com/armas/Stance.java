package com.armas;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.player.Player;

/** Quién está tumbado o deslizándose. El anfitrión tiene cliente y servidor a la vez, por eso van separados. */
public final class Stance {
	private static final Set<UUID> SERVER = ConcurrentHashMap.newKeySet();
	/** Solo para el jugador de este cliente; a los demás se les ve por la pose que envía el servidor. */
	public static volatile boolean mine;

	public static boolean down(Player p) { return (p.level().isClientSide() ? mine : SERVER.contains(p.getUUID())) && !p.isInWater() && !p.isFallFlying() && !p.isPassenger() && !p.isSpectator(); }
	public static void set(Player p, boolean on) { if (on && p.isAlive()) SERVER.add(p.getUUID()); else SERVER.remove(p.getUUID()); }
	public static void clear() { SERVER.clear(); }
}
