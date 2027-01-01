package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.Combat;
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

/** Todos contra todos, duelo por equipos y carrera de armas: comparten mapa. */
public class Ffa extends Game {
	static final int TARGET = 20;
	static final String[] RACE = {"p92", "uzi", "s1897", "ump45", "akm", "p90", "m416", "s12k", "mini14", "beryl", "m249", "slr", "kar98k", "deagle", "r1895"};

	Field arena; Scene scene;
	@Override public Scene scene() { return scene; }
	/** Mapa elegido por el anfitrión; vacío, uno distinto al azar en cada partida. */
	public static String wanted = "";
	static String lastMap = "";
	public Field field() { return arena; }
	final Map<UUID, Integer> kills = new HashMap<>();
	/** duel: hay equipos; solo: gana el equipo con más bajas. */
	final boolean race, duel, solo;
	final Replay replay;
	ServerPlayer lastKiller, lastVictim; String lastGun = "", winner = "";
	/** El mapa acaba de cambiar. */
	void mapReady() {}
	int restartAt = -1;
	final ArrayDeque<Vec3> recent = new ArrayDeque<>();
	final Map<UUID, Integer> spawned = new HashMap<>();
	/** Puntos con objetos por el suelo: al recogerlos, vuelven a los 20 segundos. */
	final List<Vec3> spots = new ArrayList<>();
	final Map<Vec3, List<ItemEntity>> ground = new HashMap<>();
	final Map<Vec3, Integer> refillAt = new HashMap<>();

	Ffa(MinecraftServer server, String mode) {
		super(server, "ffa");
		this.race = mode.equals("race"); this.duel = com.armas.Match.teams(mode) || mode.equals("infect") || mode.equals("heist"); this.solo = mode.equals("duel"); replay = new Replay(level);
		level.getWorldBorder().setSize(5.9e7); // el prop hunt lo encoge
		pickMap();
	}

	String mapId(List<String> others) { return Field.IDS.contains(wanted) ? wanted : others.get(rnd.nextInt(others.size())); }
	void pickMap() {
		var ids = new ArrayList<>(Field.IDS); ids.remove(lastMap);
		String id = mapId(ids);
		lastMap = id;
		ground.values().forEach(l -> l.forEach(e -> e.discard())); ground.clear();
		if (scene != null) scene.close();
		if (arena != null) arena.hold(false);
		arena = map("campo-" + id, () -> Field.build(id, level, rnd));
		arena.hold(true);
		scene = new Scene(level, arena, rnd, true); Scene.sky(this, Scene.pick(rnd));
		redraw(); drawMap(); // con el terreno recién hecho aún en memoria
		// Quien reaparece ya lo hace en este mapa: así no carga antes el otro
		server.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), net.minecraft.core.BlockPos.containing(arena.spawns.getFirst()), 0, 0));
		recent.clear(); spots.clear();
		for (int i = 0; i < 4000 && spots.size() < 45; i++) {
			Vec3 c = arena.spawns.get(rnd.nextInt(arena.spawns.size()));
			if (spots.stream().allMatch(s -> s.distanceToSqr(c) > 81)) spots.add(c);
		}
		com.armas.Nav.forget();
		scatter(); mapReady();
	}

	@Override void stop() { replay.stop(server.getPlayerList().getPlayers()); scene.close(); Scene.sky(this, Scene.DAY); arena.hold(false); for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, new Net.Status(0, 0, -1, 0, "")); }

	// ---- equipos ----
	static final int TEAM_TARGET = 40;
	final Map<UUID, Integer> side = new HashMap<>();
	final int[] score = new int[2];
	boolean swapped;
	/** 0 rojo, 1 azul; quien llega va al equipo con menos gente. */
	public int side(ServerPlayer p) {
		Integer s = side.get(p.getUUID());
		if (s != null) return s;
		int people = 0, total = 0; // rojos menos azules
		for (ServerPlayer o : server.getPlayerList().getPlayers()) if (side.containsKey(o.getUUID())) { int v = side.get(o.getUUID()) == 0 ? 1 : -1; total += v; if (!Bots.is(o)) people += v; }
		boolean bot = Bots.is(p), versus = com.armas.Match.together && com.armas.Match.want(mode(), people().size()) > 0;
		int to = bot ? total > 0 ? 1 : total < 0 ? 0 : versus ? 1 : 0 : versus ? 0 : people != 0 ? people > 0 ? 1 : 0 : total > 0 ? 1 : 0;
		side.put(p.getUUID(), to);
		return to;
	}
	@Override ServerPlayer spare() { int red = (int) side.values().stream().filter(v -> v == 0).count(), big = red * 2 > side.size() ? 0 : 1; return Bots.all().stream().filter(b -> !duel || side(b) == big).reduce((a, b) -> b).orElse(null); }
	@Override public boolean hostile(ServerPlayer a, ServerPlayer b) { return restartAt < 0 && enemies(a, b); }
	@Override public void fired(ServerPlayer p, Net.Trace t, String cls) { replay.shot(p, t, cls); }
	/** Merodea hacia donde hay rivales, sin saber exactamente dónde están. */
	@Override public Vec3 goal(ServerPlayer b, Bots.Mind m) {
		var style = Bots.style(b);
		// Los tiradores buscan altura; los de apoyo no se separan de los suyos, y antes de una persona que de otro bot
		if (style == Bots.Style.TIRADOR && !arena.musts.isEmpty() && rnd.nextInt(5) < 3) return Vec3.atBottomCenterOf(arena.musts.get(rnd.nextInt(arena.musts.size())));
		if (style == Bots.Style.APOYO) {
			var mate = mates(b).stream().filter(o -> o != b && o.isAlive() && !o.isSpectator()).min(Comparator.comparingDouble(o -> o.distanceTo(b) + (Bots.is(o) ? 40 : 0))).orElse(null);
			if (mate != null) { var near = com.armas.Nav.of(level).around(mate.position(), 5); if (!near.isEmpty()) return Vec3.atBottomCenterOf(near.get(rnd.nextInt(near.size()))); }
		}
		var foes = foes(b); Vec3 c = foes.isEmpty() ? null : foes.get(rnd.nextInt(foes.size())).position();
		for (int i = 0; i < 40; i++) { Vec3 v = arena.spawns.get(rnd.nextInt(arena.spawns.size())); if (c == null || v.distanceTo(c) < 24) return v; }
		return arena.spawns.get(rnd.nextInt(arena.spawns.size()));
	}
	@Override java.util.function.Consumer<ServerPlayer> memory(ServerPlayer p) {
		int k = kills.getOrDefault(p.getUUID(), 0); Integer s = side.get(p.getUUID());
		return q -> { kills.put(q.getUUID(), k); if (duel && s != null && s != side(q)) { side.put(q.getUUID(), s); hideName(q); if (!q.isSpectator()) spawn(q); } board(); };
	}
	public int score(int team) { return score[team]; }
	boolean enemies(ServerPlayer a, ServerPlayer b) { return a != b && (!duel || side(a) != side(b)); }
	@Override String teamName(ServerPlayer p) { return !duel ? "armas" : side(p) == 0 ? "armas_rojo" : "armas_azul"; }
	@Override List<ServerPlayer> mates(ServerPlayer p) { return duel ? server.getPlayerList().getPlayers().stream().filter(o -> side(o) == side(p)).toList() : List.of(); }
	/** Cada equipo sale por su extremo del mapa; cambian de lado en cada partida. */
	public boolean home(ServerPlayer p, Vec3 at) { return (side(p) == 0) != swapped ? at.z < -arena.halfZ / 3.0 : at.z > arena.halfZ / 3.0; }

	// ---- rachas ----
	record Turret(net.minecraft.world.entity.Mob body, ServerPlayer owner, int until) {}
	final Map<UUID, Integer> streaks = new HashMap<>(), radar = new HashMap<>();
	final List<Turret> turrets = new ArrayList<>();
	public int turrets() { return turrets.size(); }
	public void streak(ServerPlayer p, int n) {
		int now = server.getTickCount();
		if (n == 3) { radar.put(p.getUUID(), now + 300); reward(p, "Racha de 3: radar durante 15 segundos"); }
		if (n == 5) {
			String[] guns = {"awm", "groza", "m249", "aug"}; ItemStack g = gun(guns[rnd.nextInt(guns.length)], 7);
			List<ItemStack> loot = List.of(g, new ItemStack(Armas.ITEMS.get("ammo_" + ((GunItem) g.getItem()).stats.ammo()), 60), new ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET), new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE), new ItemStack(Armas.ITEMS.get("botiquin"), 2));
			for (ItemStack s : loot) { ItemEntity e = new ItemEntity(level, p.getX() + rnd.nextFloat() - .5, p.getY() + .4, p.getZ() + rnd.nextFloat() - .5, s, 0, .1, 0); e.setGlowingTag(true); level.addFreshEntity(e); }
			reward(p, "Racha de 5: suministro a tus pies");
		}
		if (n == 7) {
			var b = net.minecraft.world.entity.EntityTypes.COPPER_GOLEM.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
			if (b == null) return;
			b.snapTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0); b.setNoAi(true); b.setSilent(true); b.setPersistenceRequired();
			b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40); b.setHealth(40);
			b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(1.3);
			level.addFreshEntity(b); turrets.add(new Turret(b, p, now + 600)); reward(p, "Racha de 7: torreta durante 30 segundos");
		}
	}
	void reward(ServerPlayer p, String what) { title(p, "", what); level.playSound(null, p.blockPosition(), net.minecraft.sounds.SoundEvents.BEACON_POWER_SELECT, net.minecraft.sounds.SoundSource.PLAYERS, .7f, 1.4f); }
	void turretTick(int now) {
		for (Turret t : List.copyOf(turrets)) {
			if (!t.body.isAlive() || now >= t.until || t.owner.hasDisconnected()) { turrets.remove(t); t.body.discard(); continue; }
			if (now % 4 != 0) continue;
			ServerPlayer foe = server.getPlayerList().getPlayers().stream().filter(o -> o.isAlive() && !o.isSpectator() && o.level() == level && enemies(t.owner, o) && o.distanceTo(t.body) < 30 && t.body.hasLineOfSight(o)).min(Comparator.comparingDouble(o -> o.distanceTo(t.body))).orElse(null);
			if (foe == null) continue;
			Vec3 d = foe.position().add(0, foe.getBbHeight() * .6, 0).subtract(t.body.getEyePosition()).normalize();
			float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)); t.body.setYRot(yaw); t.body.setYHeadRot(yaw); t.body.setYBodyRot(yaw);
			Combat.turret(t.owner, t.body, d.add(rnd.nextGaussian() * .025, rnd.nextGaussian() * .025, rnd.nextGaussian() * .025).normalize());
		}
	}
	@Override List<Net.Mark> marks(ServerPlayer p) {
		int now = server.getTickCount();
		boolean on = server.getPlayerList().getPlayers().stream().anyMatch(o -> !enemies(p, o) && radar.getOrDefault(o.getUUID(), 0) > now);
		if (!on) return List.of();
		return server.getPlayerList().getPlayers().stream().filter(o -> enemies(p, o) && o.isAlive() && !o.isSpectator()).map(o -> new Net.Mark(Net.ENEMY, (float) o.getX(), (float) o.getZ(), "")).toList();
	}

	// ---- cámara de la baja ----
	record Cam(ServerPlayer killer, int until) {}
	final Map<UUID, Cam> cams = new HashMap<>();
	void endCam(ServerPlayer p) { cams.remove(p.getUUID()); p.setCamera(p); p.setGameMode(GameType.ADVENTURE); }

	// Consultas para las pruebas
	public long items() { return ground.values().stream().filter(l -> l.getFirst().isAlive()).count(); }
	public List<ItemEntity> firstSpot() { return ground.get(spots.getFirst()); }

	void scatter() {
		ground.values().forEach(l -> l.forEach(e -> e.discard()));
		ground.clear(); refillAt.clear();
		spots.forEach(this::place);
	}

	/** Bajas con las que se gana. */
	int target() { return race ? RACE.length : com.armas.Match.scale(TARGET); }
	/** Si hay armas por el suelo. */
	boolean guns() { return !race; }

	void place(Vec3 at) {
		List<ItemStack> what = new ArrayList<>();
		int n = rnd.nextInt(23);
		if (n >= 20) { what.add(new ItemStack(Armas.ITEMS.get(n == 22 && rnd.nextInt(3) == 0 && !race ? "sarten" : new String[] {"granada", "humo", "aturdidora", "molotov"}[rnd.nextInt(4)]))); }
		else if (n < 10) { String[] a = {"reddot", "holo", "x2", "x4", "x8", "silencer", "compensator", "flashhider", "vertical", "angled", "extmag", "quickmag", "tacstock"}; what.add(new ItemStack(Armas.ITEMS.get(a[rnd.nextInt(a.length)]))); }
		else if (n < 13) what.add(new ItemStack(Armas.ITEMS.get("venda"), 2));
		else if (n < 15) what.add(new ItemStack(Armas.ITEMS.get("botiquin")));
		else if (!guns()) what.add(new ItemStack(Armas.ITEMS.get("venda"), 3)); // en la carrera el arma se gana con bajas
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

	@Override boolean allowDamage(ServerPlayer p, ServerPlayer attacker) { return restartAt < 0 && (attacker == null || attacker == p || enemies(attacker, p)); }
	@Override void leave(ServerPlayer p) { kills.remove(p.getUUID()); side.remove(p.getUUID()); streaks.remove(p.getUUID()); radar.remove(p.getUUID()); cams.remove(p.getUUID()); board(); }

	@Override void join(ServerPlayer p) {
		kills.put(p.getUUID(), 0);
		p.setGameMode(GameType.ADVENTURE);
		spawn(p);
		title(p, race ? "Carrera de armas" : duel ? "Equipo " + (side(p) == 0 ? "rojo" : "azul") : "Todos contra todos", Field.title(arena.id) + " · " + (race ? "Cada baja te da otra arma" : "Pulsa B para elegir armas"));
		board();
	}

	/** Punto al azar de todo el mapa, lejos de los rivales, fuera de su vista y de los últimos sitios usados. */
	public Vec3 spawnPoint(List<Vec3> enemyEyes) { return spawnPoint(enemyEyes, arena.spawns); }
	Vec3 spawnPoint(List<Vec3> enemyEyes, List<Vec3> all) {
		Vec3 best = null;
		double bestScore = -Double.MAX_VALUE;
		for (int i = 0; i < 60; i++) {
			Vec3 c = all.get(rnd.nextInt(all.size()));
			double near = enemyEyes.stream().mapToDouble(e -> e.distanceTo(c)).min().orElse(999), used = recent.stream().mapToDouble(r -> r.distanceTo(c)).min().orElse(999);
			boolean seen = enemyEyes.stream().anyMatch(e -> level.clip(new ClipContext(e, c.add(0, 1.5, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS);
			if (near >= 28 && used >= 18 && !seen) { best = c; break; } // el primero que vale: así es imprevisible
			double score = Math.min(near, 28) * 2 + Math.min(used, 18) - (seen ? 40 : 0);
			if (score > bestScore) { bestScore = score; best = c; }
		}
		avoid(best);
		return best;
	}

	void avoid(Vec3 at) { recent.addLast(at); while (recent.size() > 8) recent.removeFirst(); }

	@Override void spawn(ServerPlayer p) {
		if (replay.playing() && !Bots.is(p)) { p.setGameMode(GameType.SPECTATOR); return; }
		Cam cam = cams.get(p.getUUID());
		if (cam != null && cam.killer.isAlive() && !cam.killer.hasDisconnected() && !cam.killer.isSpectator() && restartAt < 0) {
			p.getInventory().clearContent(); p.setGameMode(GameType.SPECTATOR);
			put(p, cam.killer.getX(), cam.killer.getY(), cam.killer.getZ()); p.setCamera(cam.killer);
			title(p, "", "Te ha eliminado " + cam.killer.getScoreboardName() + " con " + (cam.killer.getMainHandItem().isEmpty() ? "las manos" : cam.killer.getMainHandItem().getHoverName().getString()));
			if (Bots.is(p)) { endCam(p); spawn(p); }
			return;
		}
		cams.remove(p.getUUID());
		List<Vec3> own = duel ? arena.spawns.stream().filter(v -> home(p, v)).toList() : arena.spawns;
		Vec3 at = spawnPoint(server.getPlayerList().getPlayers().stream().filter(o -> enemies(p, o) && o.isAlive() && !o.isSpectator()).map(o -> o.getEyePosition()).toList(), own.isEmpty() ? arena.spawns : own);
		put(p, at.x, at.y, at.z);
		p.setHealth(p.getMaxHealth());
		spawned.put(p.getUUID(), server.getTickCount());
		equip(p);
	}

	void equip(ServerPlayer p) {
		p.getInventory().clearContent();
		if (race) {
			extra(p);
			give(p, 0, RACE[Math.min(kills.getOrDefault(p.getUUID(), 0), RACE.length - 1)]);
		} else {
			List<GunItem> main = Armas.GUNS.stream().filter(g -> !g.stats.cls().equals("pistol") && (!Bots.is(p) || Bots.style(p).likes(g.stats.cls()))).toList();
			List<GunItem> side = Armas.GUNS.stream().filter(g -> g.stats.cls().equals("pistol")).toList();
			Net.Loadout c = loadout(p);
			extra(p, "granada", new String[] {"humo", "aturdidora", "molotov"}[rnd.nextInt(3)]);
			give(p, 0, c.main().isEmpty() ? main.get(rnd.nextInt(main.size())).stats.id() : c.main());
			give(p, 2, c.side().isEmpty() ? side.get(rnd.nextInt(side.size())).stats.id() : c.side());
		}
		if (!race) Inv.select(p, 0);
	}

	void give(ServerPlayer p, int slot, String id) {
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

	@Override Net.MapImage drawMap() { return map("plano-" + arena.id, () -> MapDraw.draw(level, Field.title(arena.id), arena.cx - arena.halfX - 8, -arena.halfZ - 8, 2 * arena.halfX + 17, 2 * arena.halfZ + 17, arena.planTop, false)); }

	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof ServerPlayer) avoid(victim.position());
		if (victim instanceof ServerPlayer v) streaks.remove(v.getUUID());
		if (!(victim instanceof ServerPlayer v) || killer == null || killer == victim || restartAt >= 0) return;
		lastKiller = killer; lastVictim = v; lastGun = Combat.weapon;
		cams.put(v.getUUID(), new Cam(killer, server.getTickCount() + 60));
		if (!race) { int n = streaks.merge(killer.getUUID(), 1, Integer::sum); streak(killer, n); if (n >= 7) streaks.remove(killer.getUUID()); }
		int k = kills.merge(killer.getUUID(), 1, Integer::sum);
		killer.heal(6);
		if (solo) score[side(killer)]++;
		if (duel ? solo && score[side(killer)] >= com.armas.Match.scale(TEAM_TARGET) : k >= target()) finish(duel ? "el equipo " + (side(killer) == 0 ? "rojo" : "azul") : killer.getScoreboardName());
		else if (race) equip(killer);
		board();
	}

	public void finish(String who) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) title(p, "", "Gana " + who);
		winner = "Gana " + who; restartAt = Integer.MAX_VALUE;
		if (lastKiller != null && !lastKiller.hasDisconnected() && !lastVictim.hasDisconnected()) replay.begin(lastKiller, lastVictim, lastGun); else over();
	}
	void over() { restartAt = server.getTickCount() + 240; lastKiller = lastVictim = null; summary(winner); }

	@Override void tick() {
		turretTick(server.getTickCount());
		if (replay.tick(server.getPlayerList().getPlayers())) { for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) if (!Bots.is(p)) { p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p); } over(); }
		else replay.record(server.getPlayerList().getPlayers());
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			Cam cam = cams.get(p.getUUID());
			if (cam != null && p.isAlive() && (server.getTickCount() >= cam.until || !cam.killer.isAlive() || cam.killer.hasDisconnected() || restartAt >= 0)) { endCam(p); spawn(p); }
		}
		int now = server.getTickCount();
		var players = server.getPlayerList().getPlayers();
		if (restartAt >= 0 && now >= restartAt) {
			restartAt = -1;
			swapped = !swapped; score[0] = score[1] = 0; streaks.clear(); radar.clear(); cams.clear();
			turrets.forEach(q -> q.body.discard()); turrets.clear();
			pickMap();
			for (ServerPlayer p : players) { kills.put(p.getUUID(), 0); p.setCamera(p); if (p.isSpectator()) p.setGameMode(GameType.ADVENTURE); if (p.isAlive()) spawn(p); }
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
			if (p.isAlive() && !p.isSpectator() && p.getY() < Field.Y - 12) spawn(p);
		}
	}

	void board() {
		var players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(p -> !kills.containsKey(p.getUUID()));
		players.sort(Comparator.comparingInt(p -> -kills.get(p.getUUID())));
		List<String> lines = new ArrayList<>();
		if (duel) { lines.add(score[0] + "  Equipo rojo"); lines.add(score[1] + "  Equipo azul"); }
		players.stream().limit(8).forEach(p -> lines.add(kills.get(p.getUUID()) + "  " + p.getScoreboardName() + (duel ? side(p) == 0 ? " · rojo" : " · azul" : "")));
		sendBoard(race ? "CARRERA DE ARMAS" : solo ? DUEL_TITLE : duel ? modeName(mode()).toUpperCase() : FFA_TITLE, lines);
	}
}
