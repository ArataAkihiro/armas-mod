package com.armas.game;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Inv;
import com.armas.Net;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Todos contra todos. Alterna rondas normales y carrera de armas. */
public final class Ffa extends Game {
	private static final int TARGET = 20;
	private static final String[] RACE = {"p92", "uzi", "s1897", "ump45", "akm", "p90", "m416", "s12k", "mini14", "beryl", "m249", "slr", "kar98k", "deagle", "r1895"};

	private final Arena arena;
	private final Map<UUID, Integer> kills = new HashMap<>();
	private boolean race;
	private int restartAt = -1;
	private final ArrayDeque<Vec3> recent = new ArrayDeque<>();
	private final Map<UUID, Integer> spawned = new HashMap<>();
	/** Puntos con objetos por el suelo: al recogerlos, vuelven a los 20 segundos. */
	private final List<Vec3> spots = new ArrayList<>();
	private final Map<Vec3, List<ItemEntity>> ground = new HashMap<>();
	private final Map<Vec3, Integer> refillAt = new HashMap<>();

	Ffa(MinecraftServer server, boolean race) {
		super(server, "ffa");
		this.race = race;
		this.arena = map("ffa", () -> Arena.build(level, rnd));
		drawMap(); // con el terreno recién hecho aún en memoria
		for (int i = 0; i < 4000 && spots.size() < 45; i++) {
			Vec3 c = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			if (spots.stream().allMatch(s -> s.distanceToSqr(c) > 81)) spots.add(c);
		}
		scatter();
	}

	// Consultas para las pruebas
	public long items() { return ground.values().stream().filter(l -> l.getFirst().isAlive()).count(); }
	public List<ItemEntity> firstSpot() { return ground.get(spots.getFirst()); }

	private void scatter() {
		ground.values().forEach(l -> l.forEach(e -> e.discard()));
		ground.clear(); refillAt.clear();
		spots.forEach(this::place);
	}

	private void place(Vec3 at) {
		List<ItemStack> what = new ArrayList<>();
		int n = rnd.nextInt(23);
		if (n >= 20) { what.add(new ItemStack(Armas.ITEMS.get(n == 22 && rnd.nextInt(3) == 0 && !race ? "sarten" : new String[] {"granada", "humo", "aturdidora", "molotov"}[rnd.nextInt(4)]))); }
		else if (n < 10) { String[] a = {"reddot", "holo", "x2", "x4", "x8", "silencer", "compensator", "flashhider", "vertical", "angled", "extmag", "quickmag", "tacstock"}; what.add(new ItemStack(Armas.ITEMS.get(a[rnd.nextInt(a.length)]))); }
		else if (n < 13) what.add(new ItemStack(Armas.ITEMS.get("venda"), 2));
		else if (n < 15) what.add(new ItemStack(Armas.ITEMS.get("botiquin")));
		else if (race) what.add(new ItemStack(Armas.ITEMS.get("venda"), 3)); // en la carrera el arma se gana con bajas
		else {
			GunItem g = Armas.GUNS.get(rnd.nextInt(Armas.GUNS.size()));
			what.add(gun(g.stats.id(), 4));
			what.add(new ItemStack(Armas.ITEMS.get("ammo_" + g.stats.ammo()), 60));
		}
		List<ItemEntity> out = new ArrayList<>();
		for (ItemStack s : what) {
			ItemEntity e = new ItemEntity(level, at.x + out.size() * .4, at.y + .1, at.z, s, 0, 0, 0);
			e.setUnlimitedLifetime();
			level.addFreshEntity(e); out.add(e);
		}
		ground.put(at, out);
	}

	@Override void chosen(ServerPlayer p) {
		// Recién aparecido se cambia al momento; si no, en la siguiente vida
		if (!race && server.getTickCount() - spawned.getOrDefault(p.getUUID(), -999) < 200) equip(p);
		else p.sendOverlayMessage(Component.literal("Tendrás estas armas al reaparecer"));
	}

	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return restartAt < 0; }
	@Override void leave(ServerPlayer p) { kills.remove(p.getUUID()); board(); }

	@Override void join(ServerPlayer p) {
		kills.put(p.getUUID(), 0);
		p.setGameMode(GameType.ADVENTURE);
		spawn(p);
		title(p, race ? "Carrera de armas" : "Todos contra todos", race ? "Cada baja te da otra arma" : "Pulsa B para elegir armas");
		board();
	}

	/** Punto al azar de todo el mapa, lejos de los rivales, fuera de su vista y de los últimos sitios usados. */
	public Vec3 spawnPoint(List<Vec3> enemyEyes) {
		Vec3 best = null;
		double bestScore = -Double.MAX_VALUE;
		for (int i = 0; i < 60; i++) {
			Vec3 c = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			double near = enemyEyes.stream().mapToDouble(e -> e.distanceTo(c)).min().orElse(999), used = recent.stream().mapToDouble(r -> r.distanceTo(c)).min().orElse(999);
			boolean seen = enemyEyes.stream().anyMatch(e -> level.clip(new ClipContext(e, c.add(0, 1.5, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS);
			if (near >= 28 && used >= 18 && !seen) { best = c; break; } // el primero que vale: así es imprevisible
			double score = Math.min(near, 28) * 2 + Math.min(used, 18) - (seen ? 40 : 0);
			if (score > bestScore) { bestScore = score; best = c; }
		}
		avoid(best);
		return best;
	}

	private void avoid(Vec3 at) { recent.addLast(at); while (recent.size() > 8) recent.removeFirst(); }

	@Override void spawn(ServerPlayer p) {
		Vec3 at = spawnPoint(server.getPlayerList().getPlayers().stream().filter(o -> o != p && o.isAlive() && !o.isSpectator()).map(o -> o.getEyePosition()).toList());
		put(p, at.x, at.y, at.z);
		p.setHealth(p.getMaxHealth());
		spawned.put(p.getUUID(), server.getTickCount());
		equip(p);
	}

	private void equip(ServerPlayer p) {
		p.getInventory().clearContent();
		if (race) {
			extra(p);
			give(p, 0, RACE[Math.min(kills.getOrDefault(p.getUUID(), 0), RACE.length - 1)]);
		} else {
			List<GunItem> main = Armas.GUNS.stream().filter(g -> !g.stats.cls().equals("pistol")).toList();
			List<GunItem> side = Armas.GUNS.stream().filter(g -> g.stats.cls().equals("pistol")).toList();
			Net.Loadout c = loadout(p);
			extra(p, "granada", new String[] {"humo", "aturdidora", "molotov"}[rnd.nextInt(3)]);
			give(p, 0, c.main().isEmpty() ? main.get(rnd.nextInt(main.size())).stats.id() : c.main());
			give(p, 2, c.side().isEmpty() ? side.get(rnd.nextInt(side.size())).stats.id() : c.side());
		}
		if (!race) Inv.select(p, 0);
	}

	private void give(ServerPlayer p, int slot, String id) {
		ItemStack s;
		if (race) s = gun(id, 5);
		else { // solo la mira básica: el resto de accesorios se buscan por el mapa
			GunItem g = (GunItem) Armas.ITEMS.get(id);
			s = Armas.loaded(g);
			if (g.stats.slots().indexOf('S') >= 0) GunItem.setAttachment(s, 'S', switch (g.stats.cls()) { case "sr" -> "x4"; case "dmr" -> "x2"; default -> "reddot"; });
		}
		GunItem gun = (GunItem) s.getItem();
		Inv.give(p, s);
		p.getInventory().setItem(9 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
		p.getInventory().setItem(18 + slot, new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()), 99));
	}

	@Override Net.MapImage drawMap() { return map("plano-ffa", () -> MapDraw.draw(level, "Zona de pruebas", -Arena.X - 8, -Arena.Z - 8, 2 * Arena.X + 17, 2 * Arena.Z + 17, Arena.Y + 26, false)); }

	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof ServerPlayer) avoid(victim.position());
		if (!(victim instanceof ServerPlayer) || killer == null || killer == victim || restartAt >= 0) return;
		int k = kills.merge(killer.getUUID(), 1, Integer::sum);
		killer.heal(6);
		if (k >= (race ? RACE.length : TARGET)) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "¡Gana " + killer.getScoreboardName() + "!", "Siguiente: " + (race ? "todos contra todos" : "carrera de armas"));
			restartAt = server.getTickCount() + 240;
			summary("Gana " + killer.getScoreboardName());
		} else if (race) equip(killer);
		board();
	}

	@Override void tick() {
		int now = server.getTickCount();
		var players = server.getPlayerList().getPlayers();
		if (restartAt >= 0 && now >= restartAt) {
			restartAt = -1;
			race = !race;
			scatter();
			for (ServerPlayer p : players) { kills.put(p.getUUID(), 0); if (p.isAlive()) spawn(p); }
			board();
		}
		if (now % 20 == 0) board(); // al entrar, el cliente aún no puede recibirlo
		if (now % 10 == 0) for (Vec3 at : spots) {
			if (ground.get(at).getFirst().isAlive()) continue;
			if (now < refillAt.computeIfAbsent(at, k -> now + 400)) continue;
			refillAt.remove(at);
			ground.get(at).forEach(e -> e.discard());
			place(at);
		}
		for (ServerPlayer p : players) {
			if (p.isAlive() && p.getY() < Arena.Y - 12) p.teleportTo(0.5, Arena.Y + 11, 0.5);
		}
	}

	private void board() {
		var players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(p -> !kills.containsKey(p.getUUID()));
		players.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		sendBoard(race ? "CARRERA DE ARMAS" : FFA_TITLE, players.stream().limit(8).map(p -> kills.get(p.getUUID()) + "  " + p.getScoreboardName()).toList());
	}
}
