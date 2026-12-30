package com.armas.game;

import com.armas.Armas;
import com.armas.Combat;
import com.armas.GunItem;
import com.armas.game.Complex.Station;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Cooperativo por rondas: puntos, puertas, armas en la pared, ventajas y un jefe cada 10 rondas. */
public final class Zombies extends Game {
	/** Descanso entre rondas, en segundos. */
	public static final int BREAK = 20;
	private final Complex map;
	private final Map<UUID, Integer> points = new HashMap<>();
	private final Map<UUID, Set<String>> perks = new HashMap<>();
	private final Map<UUID, Integer> lastUse = new HashMap<>();
	private final Set<UUID> down = new HashSet<>();
	private final Set<String> open = new HashSet<>(), opened = new HashSet<>();
	/** Reparaciones pagadas por ronda, para que no se puedan fabricar puntos. */
	private final Map<UUID, Integer> repairs = new HashMap<>();
	private final List<Zombie> alive = new ArrayList<>();
	private int round, toSpawn, nextRoundAt = -1, restartAt = -1;
	private boolean bossPending;

	Zombies(MinecraftServer server) {
		super(server, "zombies");
		time(18000);
		map = map("zombies", () -> new Complex(level, rnd));
		reset();
	}

	// Consultas para las pruebas
	public int round() { return round; }
	public int points(ServerPlayer p) { return points.getOrDefault(p.getUUID(), 0); }
	public List<Zombie> alive() { return alive; }
	public Set<String> openCells() { return open; }
	public void addPoints(ServerPlayer p, int n) { points.merge(p.getUUID(), n, Integer::sum); board(); }

	private final List<ItemFrame> frames = new ArrayList<>();
	private void clearFrames() {
		frames.forEach(f -> f.discard()); frames.clear();
		List<ItemFrame> old = new ArrayList<>();
		level.getAllEntities().forEach(e -> { if (e instanceof ItemFrame f) old.add(f); });
		old.forEach(f -> f.discard());
	}
	@Override void stop() { clearFrames(); }

	public Vec3 start() { return map.start.center(); }
	/** Puesto más cercano al inicio de ese tipo: posición y dirección a la que mira. */
	public double[] find(String kind, String arg) {
		return map.stations.values().stream().filter(s -> s.kind().equals(kind) && (arg.isEmpty() || s.arg().equals(arg))).min(java.util.Comparator.comparingDouble(s -> s.pos().distToCenterSqr(start())))
			.map(s -> new double[] {s.pos().getX() + .5, s.pos().getY(), s.pos().getZ() + .5, s.side().getStepX(), s.side().getStepZ()}).orElseThrow();
	}
	/** Una puerta de la sala inicial: centro y sentido hacia dentro. */
	public double[] startDoor() {
		String id = map.start.id;
		String key = map.doors.keySet().stream().filter(k -> List.of(k.split("\\|")).contains(id)).sorted().findFirst().orElseThrow();
		var l = map.doors.get(key); BlockPos c = l.get(4);
		boolean alongZ = l.getFirst().getX() == l.getLast().getX();
		int in = key.startsWith(id + "|") ? -1 : 1;
		return new double[] {c.getX() + .5, Complex.Y, c.getZ() + .5, alongZ ? in : 0, alongZ ? 0 : in};
	}
	/** Abre todo, para recorrer el mapa entero. */
	public void openAll() { for (String k : map.doors.keySet()) if (opened.add(k)) { map.open(k); for (String c : k.split("\\|")) open.add(c); } }
	public Map<String, Vec3> roomViews() { Map<String, Vec3> m = new java.util.TreeMap<>(); map.rooms.values().forEach(q -> { if (q != map.start) m.putIfAbsent(q.theme, q.graves.stream().max(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(start()))).orElseThrow()); }); return m; }
	public void reroll() { reset(); }
	public String layout() { return map.rooms.size() + " salas, " + map.doors.size() + " puertas: " + map.rooms.values().stream().map(q -> q.theme + "@" + Math.round(q.center().x) + "," + Math.round(q.center().z)).sorted().toList(); }
	public List<Vec3> centers() { return map.rooms.values().stream().flatMap(q -> java.util.stream.Stream.concat(q.graves.stream(), q.keys.stream())).toList(); }

	@Override com.armas.Net.MapImage drawMap() { return MapDraw.draw(level, "Complejo 9", -Complex.R, -Complex.R, 2 * Complex.R + 1, 2 * Complex.R + 1, Complex.Y + 1, true); }
	@Override List<ServerPlayer> mates(ServerPlayer p) { return server.getPlayerList().getPlayers(); }
	@Override List<com.armas.Net.Mark> marks(ServerPlayer p) {
		List<com.armas.Net.Mark> out = new ArrayList<>();
		for (String id : open) { var q = map.rooms.get(id); out.add(new com.armas.Net.Mark(com.armas.Net.PLACE, (float) q.center().x, (float) q.center().z, q.label())); }
		Set<Station> seen = new HashSet<>();
		map.stations.values().forEach(s -> {
			if (!seen.add(s) || s.kind().equals("barricada")) return;
			boolean door = s.kind().equals("puerta");
			if (door ? opened.contains(s.arg()) || java.util.Arrays.stream(s.arg().split("\\|")).noneMatch(open::contains) : open.stream().noneMatch(id -> map.rooms.get(id).in(s.pos().getX(), s.pos().getZ()))) return;
			out.add(new com.armas.Net.Mark(door ? com.armas.Net.DOOR : com.armas.Net.SHOP, s.pos().getX() + .5f, s.pos().getZ() + .5f, door ? "" + s.cost() : label(p, s).replace("Ventaja: ", "").replace(" para tu arma", "").replace(": arma al azar", "")));
		});
		if (toSpawn == 0 && alive.size() <= 4) alive.forEach(z -> out.add(new com.armas.Net.Mark(com.armas.Net.ENEMY, (float) z.getX(), (float) z.getZ(), "")));
		return out;
	}

	private void reset() {
		alive.forEach(z -> z.discard()); alive.clear();
		clearFrames();
		map.generate(); // cada partida, un complejo distinto
		map.stations.forEach((pos, s) -> {
			if (!s.kind().equals("arma") || !pos.equals(s.pos())) return;
			ItemFrame f = new ItemFrame(level, pos, s.side());
			f.setItem(Armas.loaded((GunItem) Armas.ITEMS.get(s.arg())), false);
			level.addFreshEntity(f); frames.add(f);
		});
		redraw();
		open.clear(); opened.clear(); open.add(map.start.id);
		perks.clear(); down.clear();
		round = 0; toSpawn = 0; restartAt = -1; bossPending = false;
		nextRoundAt = server.getTickCount() + 200;
	}

	@Override void join(ServerPlayer p) {
		points.putIfAbsent(p.getUUID(), 500);
		p.getInventory().clearContent();
		if (round > 1 && !fighting().isEmpty()) { down.add(p.getUUID()); } // quien llega tarde entra en la siguiente ronda
		spawn(p);
		title(p, "Complejo 9", "Sobrevivid. Clic derecho para comprar");
		board();
	}

	@Override boolean showNames() { return true; }

	@Override void leave(ServerPlayer p) { down.remove(p.getUUID()); }

	@Override void spawn(ServerPlayer p) {
		boolean out = down.contains(p.getUUID());
		p.setGameMode(out ? GameType.SPECTATOR : GameType.ADVENTURE);
		var mates = fighting();
		Vec3 at = out && !mates.isEmpty() ? mates.getFirst().position().add(0, 1, 0) : start().add(rnd.nextInt(4) - 1.5, 0, rnd.nextInt(4) - 1.5);
		put(p, at.x, at.y, at.z);
		applyPerks(p);
		p.setHealth(p.getMaxHealth());
		if (!out && guns(p) == 0) give(p, "p1911");
	}

	private List<ServerPlayer> fighting() { return server.getPlayerList().getPlayers().stream().filter(p -> p.isAlive() && !p.isSpectator() && !down.contains(p.getUUID())).toList(); }

	private int guns(ServerPlayer p) { int n = 0; for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof GunItem) n++; return n; }

	/** Dos principales y una pistola: si no queda sitio, sustituye a la que llevas en la mano. */
	private void give(ServerPlayer p, String id) { ItemStack s = gun(id, 0); com.armas.Inv.give(p, s); ammo(p, s); }

	private void ammo(ServerPlayer p, ItemStack stack) {
		GunItem gun = (GunItem) stack.getItem();
		var item = Armas.ITEMS.get("ammo_" + gun.stats.ammo());
		int want = Math.min(400, gun.stats.mag() * 8);
		for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(item)) want -= p.getInventory().getItem(i).getCount();
		for (; want > 0; want -= 99) for (int i = 9; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) { p.getInventory().setItem(i, new ItemStack(item, Math.min(99, want))); break; }
	}

	// ---- compras ----
	private boolean owns(ServerPlayer p, String id) { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(Armas.ITEMS.get(id))) return true; return false; }
	private int cost(ServerPlayer p, Station s) { return s.kind().equals("arma") && owns(p, s.arg()) ? s.cost() / 2 : s.kind().equals("mejora") ? s.cost() * (1 + p.getMainHandItem().getOrDefault(Armas.POWER, 0)) : s.cost(); }

	private String label(ServerPlayer p, Station s) {
		return switch (s.kind()) {
			case "puerta" -> "Abrir puerta"; case "barricada" -> "Reparar barricada"; case "caja" -> "Caja misteriosa: arma al azar"; case "mejora" -> "Mejorar arma (+75% de daño)"; case "accesorios" -> "Accesorios al azar para tu arma"; case "municion" -> "Munición para tus armas";
			case "vida" -> "Ventaja: 10 corazones más"; case "velocidad" -> "Ventaja: correr más"; case "medico" -> "Ventaja: curación rápida";
			default -> (owns(p, s.arg()) ? "Munición de " : "") + Armas.ITEMS.get(s.arg()).getName(new ItemStack(Armas.ITEMS.get(s.arg()))).getString();
		};
	}

	@Override boolean use(ServerPlayer p, BlockPos pos) {
		Station s = map.stations.get(pos);
		if (s == null || p.isSpectator() || restartAt >= 0) return false;
		int now = server.getTickCount();
		if (now - lastUse.getOrDefault(p.getUUID(), -99) < 12) return true;
		lastUse.put(p.getUUID(), now);
		if (s.kind().equals("barricada")) {
			if (!opened.contains(s.arg())) return true;
			int n = map.board(s.arg(), true, b -> level.getEntitiesOfClass(LivingEntity.class, new AABB(b)).isEmpty());
			if (n > 0) { int paid = repairs.merge(p.getUUID(), 1, Integer::sum); if (paid <= 8) addPoints(p, 10); say(p, "Barricada reparada", SoundEvents.WOOD_PLACE); }
			return true;
		}
		int cost = cost(p, s);
		ItemStack held = p.getMainHandItem();
		if (points(p) < cost) { say(p, "Te faltan " + (cost - points(p)) + " puntos", SoundEvents.VILLAGER_NO); return true; }
		switch (s.kind()) {
			case "puerta" -> { if (opened.contains(s.arg())) return false; opened.add(s.arg()); map.open(s.arg()); for (String c : s.arg().split("\\|")) open.add(c); }
			case "arma" -> { if (owns(p, s.arg())) { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(Armas.ITEMS.get(s.arg()))) ammo(p, p.getInventory().getItem(i)); } else give(p, s.arg()); }
			case "caja" -> { var options = Armas.GUNS.stream().map(g -> g.stats.id()).filter(id -> !owns(p, id)).toList(); give(p, options.get(rnd.nextInt(options.size()))); }
			case "municion" -> { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof GunItem) ammo(p, p.getInventory().getItem(i)); }
			case "mejora" -> { if (!(held.getItem() instanceof GunItem) || held.getOrDefault(Armas.POWER, 0) >= 3) { say(p, "Esta arma no se puede mejorar más", SoundEvents.VILLAGER_NO); return true; } held.set(Armas.POWER, held.getOrDefault(Armas.POWER, 0) + 1); }
			case "accesorios" -> { if (!(held.getItem() instanceof GunItem g)) return true; ItemStack model = gun(g.stats.id(), 9); for (char c : g.stats.slots().toCharArray()) GunItem.setAttachment(held, c, GunItem.attachment(model, c)); held.set(Armas.AMMO, Math.min(GunItem.ammo(held), g.magSize(held))); }
			default -> { if (!perks.computeIfAbsent(p.getUUID(), k -> new HashSet<>()).add(s.kind())) { say(p, "Ya tienes esta ventaja", SoundEvents.VILLAGER_NO); return true; } applyPerks(p); }
		}
		addPoints(p, -cost);
		say(p, "Comprado: " + label(p, s), SoundEvents.EXPERIENCE_ORB_PICKUP);
		return true;
	}

	private void say(ServerPlayer p, String text, SoundEvent sound) {
		p.sendOverlayMessage(Component.literal(text));
		level.playSound(null, p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, .6f, 1);
	}

	private boolean perk(ServerPlayer p, String k) { return perks.getOrDefault(p.getUUID(), Set.of()).contains(k); }
	private void applyPerks(ServerPlayer p) { attr(p, Attributes.MAX_HEALTH, perk(p, "vida") ? 40 : 20); attr(p, Attributes.MOVEMENT_SPEED, perk(p, "velocidad") ? .122 : .1); }
	@Override int regenDelay(ServerPlayer p) { return perk(p, "medico") ? 40 : 100; }
	private static void attr(LivingEntity e, Holder<Attribute> a, double v) { var i = e.getAttribute(a); if (i != null) i.setBaseValue(v); }

	// ---- combate ----
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return attacker == null && restartAt < 0; }
	@Override void damaged(LivingEntity victim, ServerPlayer attacker) { if (attacker != null && victim instanceof Zombie) addPoints(attacker, 10); }

	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof Zombie z && alive.remove(z)) { if (killer != null) addPoints(killer, Combat.lastHead ? 100 : 60); else board(); }
		if (victim instanceof ServerPlayer p && restartAt < 0) {
			down.add(p.getUUID());
			for (ServerPlayer o : server.getPlayerList().getPlayers()) o.sendSystemMessage(Component.literal(p.getScoreboardName() + " ha caído. Volverá si superáis la ronda."));
			if (fighting().isEmpty()) {
				for (ServerPlayer o : server.getPlayerList().getPlayers()) title(o, "Fin de la partida", "Habéis llegado a la ronda " + round);
				restartAt = server.getTickCount() + 200;
			}
		}
	}

	private void startRound() {
		round++;
		repairs.clear();
		int players = Math.max(1, fighting().size());
		toSpawn = 5 + round * 3 + (players - 1) * (2 + round);
		bossPending = round % 10 == 0;
		nextRoundAt = -1;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "Ronda " + round, bossPending ? "Se acerca algo enorme" : "");
		board();
	}

	private Vec3 spawnPoint(List<ServerPlayer> players) {
		List<Vec3> all = new ArrayList<>(), good = new ArrayList<>();
		for (String c : open) for (Vec3 v : map.graves(c)) {
			double d = players.stream().mapToDouble(p -> p.position().distanceTo(v)).min().orElse(99);
			if (d > 5) all.add(v);
			if (d > 9 && d < 38) good.add(v);
		}
		var from = good.isEmpty() ? all : good;
		return from.isEmpty() ? start() : from.get(rnd.nextInt(from.size()));
	}

	private void spawnZombie(List<ServerPlayer> players) {
		Zombie z = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.EVENT);
		if (z == null) return;
		Vec3 at = spawnPoint(players);
		z.snapTo(at.x, at.y, at.z, rnd.nextFloat() * 360, 0);
		z.setBaby(false);
		z.setPersistenceRequired();
		double hp = 12 + round * 4, speed = Math.min(.33, .2 + round * .006 + rnd.nextFloat() * .04), damage = 4 + round * .25, scale = 1;
		int kind = rnd.nextInt(10);
		if (bossPending) { bossPending = false; hp *= 25; scale = 1.9; speed = .27; damage *= 2.5; z.setCustomName(Component.literal("Coloso")); z.setCustomNameVisible(true); }
		else if (round >= 5 && kind == 0) { hp *= 4; scale = 1.3; speed = .2; damage *= 1.5; z.setCustomName(Component.literal("Bruto")); }
		else if (round >= 3 && kind <= 2) { hp *= .6; speed = .35; scale = .92; z.setCustomName(Component.literal("Corredor")); }
		attr(z, Attributes.MAX_HEALTH, Math.min(1000, hp)); attr(z, Attributes.MOVEMENT_SPEED, speed); attr(z, Attributes.ATTACK_DAMAGE, damage);
		attr(z, Attributes.SCALE, scale); attr(z, Attributes.FOLLOW_RANGE, 64); if (scale > 1) attr(z, Attributes.KNOCKBACK_RESISTANCE, 1);
		z.setHealth(z.getMaxHealth());
		level.addFreshEntity(z);
		alive.add(z);
		toSpawn--;
	}

	@Override void tick() {
		int now = server.getTickCount();
		var all = server.getPlayerList().getPlayers();
		if (restartAt >= 0) {
			if (now < restartAt) return;
			reset();
			for (ServerPlayer p : all) { points.put(p.getUUID(), 500); p.getInventory().clearContent(); if (p.isAlive()) spawn(p); }
			board();
			return;
		}
		var players = fighting();
		if (players.isEmpty()) return;
		if (nextRoundAt >= 0 && now >= nextRoundAt) startRound();
		if (nextRoundAt >= 0 && now % 20 == 0) board(); // cuenta atrás
		alive.removeIf(z -> z.isRemoved() || !z.isAlive());
		if (toSpawn > 0 && alive.size() < 28 && now % Math.max(6, 24 - round) == 0) spawnZombie(players);
		if (round > 0 && nextRoundAt < 0 && toSpawn == 0 && alive.isEmpty()) {
			nextRoundAt = now + BREAK * 20;
			var back = new HashSet<>(down);
			down.clear();
			for (ServerPlayer p : all) { if (back.contains(p.getUUID()) && p.isAlive()) spawn(p); title(p, "Ronda superada", "Siguiente en " + BREAK + " segundos"); }
		}
		if (now % 20 == 0) for (Zombie z : alive) {
			ServerPlayer near = players.stream().min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(z))).orElseThrow();
			z.setTarget(near);
			if (near.distanceTo(z) > 45 || z.getY() < Complex.Y - 3) { Vec3 v = spawnPoint(players); z.teleportTo(v.x, v.y, v.z); }
		}
		// Los zombies arrancan las tablas que tienen delante
		if (now % 30 == 0) for (String key : opened) {
			var boards = map.boards(key).stream().filter(b -> !level.getBlockState(b).isAir()).toList();
			if (boards.isEmpty() || alive.stream().noneMatch(z -> boards.stream().anyMatch(b -> b.distToCenterSqr(z.position()) < 5))) continue;
			map.board(key, false, b -> true);
			level.playSound(null, boards.getFirst(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.HOSTILE, 1, 1);
		}
		if (now % 8 == 0) for (ServerPlayer p : players) {
			Station best = null; double d = 3.2 * 3.2;
			for (var e : map.stations.entrySet()) {
				double q = e.getKey().distToCenterSqr(p.getX(), p.getEyeY(), p.getZ());
				if (q < d && !(e.getValue().kind().equals("puerta") && opened.contains(e.getValue().arg())) && !(e.getValue().kind().equals("barricada") && !opened.contains(e.getValue().arg()))) { d = q; best = e.getValue(); }
			}
			if (best != null && now - lastUse.getOrDefault(p.getUUID(), -99) > 30) p.sendOverlayMessage(Component.literal("Clic derecho: " + label(p, best) + (cost(p, best) > 0 ? "  [" + cost(p, best) + "]" : "")));
		}
		for (ServerPlayer p : players) if (p.getY() < Complex.Y - 6) p.teleportTo(start().x, Complex.Y, start().z);
	}

	private void board() {
		int left = (nextRoundAt - server.getTickCount() + 19) / 20;
		sendBoard(nextRoundAt >= 0 ? "RONDA " + (round + 1) + " EN " + Math.max(0, left) + " s" : "ZOMBIES · RONDA " + round, server.getPlayerList().getPlayers().stream().limit(8).map(p -> points(p) + "  " + p.getScoreboardName() + (down.contains(p.getUUID()) ? " (caído)" : "")).toList());
	}
}
