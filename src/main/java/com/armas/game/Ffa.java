package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Todos contra todos. Alterna rondas normales y carrera de armas. */
final class Ffa extends Game {
	private static final int TARGET = 20;
	private static final String[] RACE = {"p92", "uzi", "s1897", "ump45", "akm", "p90", "m416", "s12k", "mini14", "beryl", "m249", "slr", "kar98k", "deagle", "r1895"};

	private final Arena arena;
	private final Map<UUID, Integer> kills = new HashMap<>();
	private boolean race;
	private int restartAt = -1;

	Ffa(MinecraftServer server) {
		super(server);
		this.arena = Arena.build(level, rnd);
	}

	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return restartAt < 0; }
	@Override void leave(ServerPlayer p) { kills.remove(p.getUUID()); board(); }

	@Override void join(ServerPlayer p) {
		kills.put(p.getUUID(), 0);
		p.setGameMode(GameType.ADVENTURE);
		spawn(p);
		title(p, race ? "Carrera de armas" : "Todos contra todos", race ? "Cada baja te da otra arma" : "Gana quien llegue a " + TARGET);
		board();
	}

	private Vec3 spawnPoint(LivingEntity who) {
		// De 16 puntos al azar, el que deje al rival más cercano a unos 32 bloques: ni encima ni en la otra punta
		Vec3 best = arena.spawns.getFirst();
		double bestD = Double.MAX_VALUE;
		for (int i = 0; i < 16; i++) {
			Vec3 c = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			double d = 1e9;
			for (ServerPlayer o : server.getPlayerList().getPlayers()) if (o != who && o.isAlive()) d = Math.min(d, o.position().distanceToSqr(c));
			double score = Math.abs(Math.sqrt(d) - 32);
			if (score < bestD) { bestD = score; best = c; }
		}
		return best;
	}

	@Override void spawn(ServerPlayer p) {
		Vec3 at = spawnPoint(p);
		p.teleportTo(at.x, at.y, at.z);
		p.setHealth(p.getMaxHealth());
		equip(p);
	}

	private void equip(ServerPlayer p) {
		p.getInventory().clearContent();
		if (race) {
			give(p, 0, RACE[Math.min(kills.getOrDefault(p.getUUID(), 0), RACE.length - 1)]);
		} else {
			List<GunItem> main = Armas.GUNS.stream().filter(g -> !g.stats.cls().equals("pistol")).toList();
			List<GunItem> side = Armas.GUNS.stream().filter(g -> g.stats.cls().equals("pistol")).toList();
			give(p, 0, main.get(rnd.nextInt(main.size())).stats.id());
			give(p, 1, side.get(rnd.nextInt(side.size())).stats.id());
		}
		p.getInventory().setSelectedSlot(0);
	}

	private void give(ServerPlayer p, int slot, String id) {
		ItemStack s = gun(id, 5);
		GunItem gun = (GunItem) s.getItem();
		p.getInventory().setItem(slot, s);
		p.getInventory().setItem(9 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
		p.getInventory().setItem(18 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
	}

	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (!(victim instanceof ServerPlayer) || killer == null || killer == victim || restartAt >= 0) return;
		int k = kills.merge(killer.getUUID(), 1, Integer::sum);
		killer.heal(6);
		if (k >= (race ? RACE.length : TARGET)) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "¡Gana " + killer.getScoreboardName() + "!", "Siguiente: " + (race ? "todos contra todos" : "carrera de armas"));
			restartAt = server.getTickCount() + 160;
		} else if (race) equip(killer);
		board();
	}

	@Override void tick() {
		int now = server.getTickCount();
		var players = server.getPlayerList().getPlayers();
		if (restartAt >= 0 && now >= restartAt) {
			restartAt = -1;
			race = !race;
			for (ServerPlayer p : players) { kills.put(p.getUUID(), 0); if (p.isAlive()) spawn(p); }
			board();
		}
		for (ServerPlayer p : players) {
			if (p.isAlive() && p.getY() < Arena.Y - 12) p.teleportTo(0.5, Arena.Y + 11, 0.5);
		}
	}

	private void board() {
		var players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(p -> !kills.containsKey(p.getUUID()));
		players.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		sendBoard(race ? "CARRERA DE ARMAS" : "TODOS CONTRA TODOS", players.stream().limit(8).map(p -> kills.get(p.getUUID()) + "  " + p.getScoreboardName()).toList());
	}
}
