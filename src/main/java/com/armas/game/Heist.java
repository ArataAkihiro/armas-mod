package com.armas.game;

import com.armas.Armas;
import com.armas.Bots;
import com.armas.Match;
import com.armas.Nav;
import com.armas.Net;
import com.armas.Vehicle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Atraco: todos juntos contra la policía. Entrar, tarjeta, taladro, botín y huida en coche. */
public final class Heist extends Ffa {
	public enum Phase { ENTER, CARD, DRILL, LOOT, ESCAPE, OVER }
	private static final int THIEF = 0, POLICE = 1;
	private Phase phase = Phase.ENTER;
	private int since, began, lives, wave, waveAt, work, drill, jamAt, jams, total, saved, leaveAt = -1;
	private boolean jammed;
	private BlockPos desk;
	private Set<UUID> out; private Map<UUID, Display.ItemDisplay> carried;
	private final List<Vec3> loose = new ArrayList<>(); private final List<Display.ItemDisplay> shown = new ArrayList<>();
	private final List<Vehicle> vans = new ArrayList<>();
	private Display.ItemDisplay tool;

	Heist(MinecraftServer server) { super(server, "heist"); out = new HashSet<>(); carried = new HashMap<>(); setup(); }
	@Override String mapId(List<String> ids) { return "banco"; }
	private Bank bank() { return (Bank) arena; }
	private int now() { return server.getTickCount(); }

	// Consultas para las pruebas
	public Phase phase() { return phase; }
	public int lives() { return lives; }
	public int saved() { return saved; }
	public int total() { return total; }
	public boolean jammed() { return jammed; }
	public List<Vehicle> vans() { return vans; }
	public Vec3 place() { return aim(); }
	public Vec3 exit() { return Vec3.atBottomCenterOf(bank().exit()); }
	public void hurryDrill() { if (tool == null) return; drill = Math.min(drill, 20); jams = 0; jammed = false; }
	public List<Vec3> loose() { return loose; }

	private List<ServerPlayer> all() { return server.getPlayerList().getPlayers(); }
	private List<ServerPlayer> thieves() { return all().stream().filter(p -> side(p) == THIEF).toList(); }
	private List<ServerPlayer> up() { return thieves().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList(); }
	private void tell(String a, String b) { for (ServerPlayer p : thieves()) title(p, a, b); }
	private void noise(Vec3 at, SoundEvent s, float volume, float pitch) { level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch); }

	// ---- bandos ----
	@Override public int side(ServerPlayer p) {
		if (!Bots.is(p)) { side.put(p.getUUID(), THIEF); return THIEF; }
		Integer s = side.get(p.getUUID()); if (s != null) return s;
		int s2 = helpers() < Match.helpers(people().size()) ? THIEF : POLICE; side.put(p.getUUID(), s2); return s2;
	}
	private long helpers() { return Bots.all().stream().filter(b -> side.getOrDefault(b.getUUID(), -1) == THIEF).count(); }
	@Override ServerPlayer spare() { int want = helpers() > Match.helpers(people().size()) ? THIEF : POLICE; return Bots.all().stream().filter(b -> side(b) == want).findFirst().orElse(null); }
	@Override public boolean home(ServerPlayer p, Vec3 v) {
		double x = v.x - arena.cx;
		if (side(p) == THIEF) return phase.ordinal() < 2 ? x < -26 && Math.abs(v.z) < 12 : Math.abs(x) < 20 && v.z > -30 && v.z < -8;
		return phase.ordinal() < 2 ? Math.abs(x) < 21 && v.z < -14 && v.z > -43 : phase == Phase.ESCAPE ? x > 5 && x < 50 && Math.abs(v.z) > 9 : Math.abs(x) > 34 || v.z > 26;
	}
	@Override public void streak(ServerPlayer p, int n) {}
	@Override boolean allowDamage(ServerPlayer p, ServerPlayer by) { return super.allowDamage(p, by) && phase != Phase.OVER; }

	// ---- montar y desmontar ----
	@Override void mapReady() { if (out != null) setup(); }
	private void setup() {
		clean(); phase = Phase.ENTER; since = began = now(); lives = 3 + 2 * people().size() - Match.level; saved = 0; total = 0; wave = 0; waveAt = 0; work = 0; jammed = false; leaveAt = -1; out.clear();
		desk = bank().desks().get(rnd.nextInt(3)); tool = show(new ItemStack(Items.NAME_TAG), Vec3.atBottomCenterOf(desk).add(0, 1.2, -1.6), .7f);
		for (BlockPos p : bank().gate()) level.setBlock(p, Blocks.NETHERITE_BLOCK.defaultBlockState(), 2); Nav.forget();
	}
	private void van() { int n = vans.size(); BlockPos v = bank().van(n); vans.add(Vehicle.spawn(level, "coche", v.getX() + .5, v.getY() + .1, v.getZ() + .5, -90)); }
	private void clean() {
		shown.forEach(d -> d.discard()); shown.clear(); loose.clear(); if (carried != null) { carried.values().forEach(d -> d.discard()); carried.clear(); }
		if (tool != null) tool.discard(); tool = null; for (Vehicle v : vans) { v.ejectPassengers(); v.discard(); } vans.clear();
	}
	@Override void stop() { clean(); for (ServerPlayer p : all()) p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20); super.stop(); }
	private Display.ItemDisplay show(ItemStack s, Vec3 at, float size) {
		Display.ItemDisplay d = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.EVENT);
		d.setItemStack(s); d.setTransformation(new com.mojang.math.Transformation(null, null, new org.joml.Vector3f(size), null)); d.setPosRotInterpolationDuration(2); d.setGlowingTag(true);
		d.snapTo(at.x, at.y, at.z, 0, 0); level.addFreshEntity(d); return d;
	}

	// ---- jugadores ----
	@Override void join(ServerPlayer p) { side(p); super.join(p); if (side(p) == THIEF) title(p, "Atraco", "Entrad en el banco"); }
	@Override void leave(ServerPlayer p) { drop(p); out.remove(p.getUUID()); super.leave(p); }
	@Override void spawn(ServerPlayer p) {
		if (side(p) == THIEF) { if (out.contains(p.getUUID()) && !cams.containsKey(p.getUUID())) { watch(p); return; } super.spawn(p); return; }
		// Antes de la alarma solo hay unos pocos guardias; después, quien cae llega con la siguiente patrulla
		if (phase.ordinal() >= 2 ? now() < waveAt : wave == 0 && Bots.all().stream().filter(b -> b != p && side(b) == POLICE && b.isAlive() && !b.isSpectator()).count() >= 3 + people().size()) { p.getInventory().clearContent(); p.setGameMode(GameType.SPECTATOR); put(p, arena.cx, Field.Y + 30, 0); return; }
		p.setGameMode(GameType.ADVENTURE); super.spawn(p);
		// Los primeros son guardias de seguridad; luego, cada vez mejor equipados
		double hp = Math.min(24, 11 + wave * 1.5 + Match.level * 2); p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp); p.setHealth((float) hp);
		if (phase.ordinal() < 2) { p.getInventory().clearContent(); extra(p); give(p, 0, List.of("ump45", "s1897", "uzi").get(rnd.nextInt(3))); com.armas.Inv.select(p, 0); }
	}
	private void watch(ServerPlayer p) {
		p.getInventory().clearContent(); p.setGameMode(GameType.SPECTATOR); var l = up().stream().filter(o -> o != p).toList();
		if (l.isEmpty()) { p.setCamera(p); put(p, arena.cx, Field.Y + 14, -6); } else { ServerPlayer m = l.get(rnd.nextInt(l.size())); put(p, m.getX(), m.getY(), m.getZ()); p.setCamera(m); title(p, "", "Vuelves en la siguiente fase"); }
	}
	private void drop(ServerPlayer p) {
		var d = carried == null ? null : carried.remove(p.getUUID()); if (d == null) return; d.discard(); lay(p.position()); tell("", "Una bolsa ha caído al suelo");
	}
	private void lay(Vec3 at) { loose.add(at); shown.add(show(new ItemStack(Items.GOLD_BLOCK), at.add(0, .3, 0), .55f)); }
	@Override void death(LivingEntity victim, ServerPlayer killer) {
		if (victim instanceof ServerPlayer p && side(p) == THIEF && phase != Phase.OVER) { drop(p); p.stopRiding(); if (lives > 0) lives--; else out.add(p.getUUID()); }
		super.death(victim, killer);
		if (phase != Phase.OVER && !thieves().isEmpty() && thieves().stream().allMatch(p -> out.contains(p.getUUID()))) end(false);
	}
	@Override public void finish(String who) { end(false); }
	private void end(boolean won) {
		if (phase == Phase.OVER) return;
		phase = Phase.OVER; int s = (now() - began) / 20; winner = won ? String.format("¡Golpe perfecto! %d:%02d", s / 60, s % 60) : "Os han cazado"; tell(won ? "¡Lo habéis logrado!" : "Se acabó", winner);
		for (ServerPlayer p : all()) level.playSound(null, p.blockPosition(), won ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, .6f, 1.2f);
		restartAt = Integer.MAX_VALUE; over();
	}

	// ---- fases ----
	private void next(Phase p, String a, String b) {
		phase = p; since = now(); work = 0; lives++; tell(a, b); for (ServerPlayer o : thieves()) level.playSound(null, o.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, .7f, 1.3f);
		var back = List.copyOf(out); out.clear(); for (UUID id : back) { ServerPlayer q = server.getPlayerList().getPlayer(id); if (q != null) { q.setCamera(q); q.setGameMode(GameType.ADVENTURE); if (q.isAlive()) spawn(q); } }
		board();
	}
	/** Quien mantiene F junto a ese punto, y cuánto lleva. Devuelve true al completarlo. */
	private boolean hold(Vec3 at, double r, int ticks, String what) {
		ServerPlayer p = up().stream().filter(o -> o.position().distanceTo(at) < r).min(Comparator.comparingInt(o -> acting(o) ? 0 : 1)).orElse(null);
		if (p == null || !acting(p)) { work = 0; if (p != null && now() % 20 == 0) p.sendOverlayMessage(Component.literal("Mantén F para " + what)); return false; }
		if (work++ % 5 == 0) p.sendOverlayMessage(Component.literal("Espera: " + work * 100 / ticks + "%"));
		if (work < ticks) return false;
		work = 0; kills.merge(p.getUUID(), 2, Integer::sum); return true;
	}
	/** Donde hay que ir ahora. */
	private Vec3 aim() {
		return switch (phase) { case ENTER -> Vec3.atBottomCenterOf(bank().lobby()); case CARD -> Vec3.atBottomCenterOf(desk); case DRILL -> Vec3.atBottomCenterOf(bank().drill()); case LOOT -> loose.isEmpty() ? vans.getFirst().position() : loose.getFirst(); default -> exit(); };
	}
	private void drill(int now) {
		Vec3 at = Vec3.atBottomCenterOf(bank().drill());
		if (tool == null) { if (hold(at, 2.4, 40, "colocar el taladro")) { tool = show(new ItemStack(Items.PISTON), at.add(-.5, 1.1, -.2), .8f); drill = Match.scale(75) * 20; jams = 2 + Match.level / 2; jamAt = drill - 300 - rnd.nextInt(200); alarm(now); } return; }
		if (jammed) {
			if (now % 10 == 0) { level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.3, at.z, 6, .3, .3, .3, .01); noise(at, SoundEvents.FIRE_EXTINGUISH, .5f, .7f); }
			if (hold(at, 2.4, 40, "arreglar el taladro")) { jammed = false; tell("", "El taladro vuelve a girar"); } return;
		}
		if (now % 6 == 0) { level.sendParticles(ParticleTypes.CRIT, at.x - .5, at.y + 1.1, at.z - .6, 6, .2, .2, .1, .2); noise(at, SoundEvents.GRINDSTONE_USE, .7f, 1.5f); }
		if (--drill <= jamAt && jams > 0) { jams--; jammed = true; jamAt = drill - 300 - rnd.nextInt(250); tell("¡Atascado!", "Volved a la cámara y arreglad el taladro"); return; }
		if (drill > 0) return;
		for (BlockPos p : bank().gate()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2); Nav.forget(); tool.discard(); tool = null; noise(at, SoundEvents.GENERIC_EXPLODE.value(), 2, .7f); level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 1, at.z - 1, 6, .8, .8, .5, 0);
		total = Math.clamp(1 + thieves().size(), 2, 6); for (int i = 0; i < total; i++) lay(Vec3.atBottomCenterOf(bank().bags()).add(i % 3 * 1.6 - 1.6, 0, i / 3 * 1.8 - .9));
		while (vans.size() < (thieves().size() + 3) / 4) van();
		next(Phase.LOOT, "¡Cámara abierta!", "Llevad las " + total + " bolsas al coche");
	}
	private void alarm(int now) { wave = 1; waveAt = now; tell("¡Alarma!", "Aguantad mientras el taladro trabaja"); for (ServerPlayer p : all()) level.playSound(null, p.blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 1, 1.3f); }
	private void loot(int now) {
		for (var e : List.copyOf(carried.entrySet())) {
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey()); if (p == null) { carried.remove(e.getKey()).discard(); lay(aim()); continue; }
			e.getValue().snapTo(p.getX(), p.getY() + 2.3, p.getZ(), p.getYRot(), 0);
			if (vans.stream().noneMatch(v -> v.distanceTo(p) < 4)) continue;
			carried.remove(e.getKey()).discard(); saved++; kills.merge(p.getUUID(), 3, Integer::sum); noise(p.position(), SoundEvents.ARMOR_EQUIP_GOLD.value(), 1, .8f); tell("", "Bolsas a salvo: " + saved + " de " + total); board();
		}
		for (int i = loose.size() - 1; i >= 0; i--) { Vec3 at = loose.get(i); for (ServerPlayer p : up()) if (!carried.containsKey(p.getUUID()) && !p.isPassenger() && p.position().distanceTo(at) < 1.5) { loose.remove(i); shown.remove(i).discard(); carried.put(p.getUUID(), show(new ItemStack(Items.GOLD_BLOCK), p.position().add(0, 2.3, 0), .5f)); title(p, "", "Llévala al coche"); noise(at, SoundEvents.BUNDLE_INSERT, 1, .8f); break; } }
		if (saved >= total) next(Phase.ESCAPE, "¡Al coche!", "Huid por el túnel del este");
	}
	private void escape(int now) {
		var up = up(); long gone = up.stream().filter(p -> Math.hypot(p.getX() - exit().x, p.getZ() - exit().z) < 9).count();
		if (gone > 0 && leaveAt < 0) { leaveAt = now + 25 * 20; tell("", "Los demás tenéis 25 segundos para llegar"); }
		if (now % 8 == 0) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, exit().x, exit().y + 1, exit().z, 14, 1, 1, 4, 0);
		if (gone > 0 && (gone == up.size() && lives >= 0 || now >= leaveAt)) end(true);
		// Si se quedan sin coche, llega otro
		if (now % 40 == 0) { vans.removeIf(Vehicle::isRemoved); if (vans.isEmpty()) { van(); tell("", "Otro coche os espera en la avenida"); } }
	}

	@Override void tick() {
		super.tick(); int now = now();
		if (restartAt >= 0 || phase == Phase.OVER) return;
		switch (phase) {
			case ENTER -> { if (up().stream().anyMatch(p -> Math.abs(p.getX() - arena.cx) < 21 && p.getZ() < -13 && p.getZ() > -44)) next(Phase.CARD, "Dentro", "La tarjeta está en un despacho de arriba"); }
			case CARD -> { if (tool != null && hold(Vec3.atBottomCenterOf(desk), 2.4, 30, "coger la tarjeta")) { tool.discard(); tool = null; next(Phase.DRILL, "Tarjeta conseguida", "Colocad el taladro en la cámara acorazada"); } }
			case DRILL -> drill(now); case LOOT -> loot(now); case ESCAPE -> escape(now); default -> {}
		}
		if (phase == Phase.OVER) return;
		if (vans.isEmpty() && now - began > 20) van();
		// Patrullas: quienes han caído vuelven juntos cada cierto tiempo
		if (wave > 0 && now >= waveAt) {
			waveAt = now; for (ServerPlayer b : Bots.all()) if (side(b) == POLICE && b.isSpectator()) spawn(b); wave++; waveAt = now + 20 * Math.max(9, 17 - wave - Match.level);
		} else if (wave == 0 && phase == Phase.CARD && now - since > 60 * 20) { wave = 1; waveAt = now; }
		if (now % 40 == 0) { // junto al coche se repone munición
			for (ServerPlayer p : up()) if (!Bots.is(p) && vans.stream().anyMatch(v -> v.distanceTo(p) < 5)) { var s = p.getInventory().getItem(0); if (s.getItem() instanceof com.armas.GunItem g) p.getInventory().setItem(9, new ItemStack(Armas.ITEMS.get("ammo_" + g.stats.ammo()), 99)); }
			for (ServerPlayer p : all()) if (out.contains(p.getUUID()) && !(p.getCamera() instanceof ServerPlayer c && c != p && c.isAlive() && !c.isSpectator())) watch(p);
		}
		if (now % 10 == 0) for (ServerPlayer p : all()) send(p, new Net.Status(0, 0, phase == Phase.DRILL && tool != null ? drill / 20 : leaveAt >= 0 ? Math.max(0, leaveAt - now) / 20 : (now - began) / 20, -1, text()));
	}
	private String text() { return switch (phase) { case ENTER -> "1/5 · Entrad en el banco"; case CARD -> "2/5 · Buscad la tarjeta arriba"; case DRILL -> tool == null ? "3/5 · Colocad el taladro" : jammed ? "3/5 · ¡Taladro atascado!" : "3/5 · Aguantad"; case LOOT -> "4/5 · Bolsas " + saved + " de " + total; case ESCAPE -> "5/5 · Huid por el túnel"; default -> ""; }; }

	@Override List<Net.Pin> pins(ServerPlayer p) {
		if (side(p) != THIEF || phase == Phase.OVER || vans.isEmpty()) return List.of();
		List<Net.Pin> l = new ArrayList<>(); boolean full = carried.containsKey(p.getUUID());
		if (phase == Phase.CARD) for (BlockPos d : bank().desks()) l.add(pin(Vec3.atBottomCenterOf(d), 0, "Despacho"));
		else if (phase == Phase.LOOT) { if (full) l.add(pin(vans.getFirst().position(), 0, "Coche")); else for (Vec3 v : loose) l.add(pin(v, 0, "Bolsa")); }
		else l.add(pin(aim(), phase == Phase.DRILL && tool != null ? 1 - drill / (float) (Match.scale(75) * 20) : 0, switch (phase) { case ENTER -> "Banco"; case DRILL -> jammed ? "¡Atascado!" : "Taladro"; default -> "Salida"; }));
		if (phase == Phase.ESCAPE && !p.isPassenger()) for (Vehicle v : vans) l.add(pin(v.position(), 0, "Coche"));
		return l;
	}
	private static Net.Pin pin(Vec3 v, float k, String s) { return new Net.Pin(Net.PIN_ZONE, -1, (float) v.x, (float) v.y + 2.2f, (float) v.z, k, s); }

	// ---- bots ----
	private boolean human() { return up().stream().anyMatch(p -> !Bots.is(p)); }
	private Vec3 close(Vec3 at, int steps) { var l = Nav.of(level).around(at, steps); return l.isEmpty() ? at : Vec3.atBottomCenterOf(l.get(rnd.nextInt(l.size()))); }
	/** Si a este bot le toca encargarse: en lo principal deja primero un rato a las personas. */
	private boolean mine(ServerPlayer b) {
		boolean time = switch (phase) { case ENTER -> !human() || now() - since > 700; case CARD -> !human() || now() - since > 500; case DRILL -> tool == null ? !human() || now() - since > 400 : jammed; default -> false; };
		return time && up().stream().filter(o -> Bots.is(o)).min(Comparator.comparingDouble(o -> o.position().distanceTo(aim()))).orElse(null) == b;
	}
	/** El coche de la huida es blindado, y más mientras espera vacío. */
	@Override public float wreck(Vehicle v) { return v.getPassengers().isEmpty() ? .15f : .4f; }
	/** Antes de la alarma los guardias no abandonan el banco. */
	private boolean astray(ServerPlayer b) { return side(b) == POLICE && phase.ordinal() < 2 && (Math.abs(b.getX() - arena.cx) > 25 || b.getZ() > -8 || b.getZ() < -46); }
	@Override public boolean rush(ServerPlayer b) { return astray(b) || side(b) == THIEF && (carried.containsKey(b.getUUID()) || phase.ordinal() >= 3 || mine(b)); }
	@Override public boolean wait(ServerPlayer b, Bots.Mind m) { return side(b) == THIEF && phase == Phase.DRILL ? rnd.nextInt(160) > 0 : rnd.nextInt(70) > 0; }
	@Override public Vec3 goal(ServerPlayer b, Bots.Mind m) {
		if (phase == Phase.OVER) return null;
		if (side(b) == POLICE) {
			if (phase.ordinal() < 2) { var in = arena.spawns.stream().filter(v -> home(b, v)).toList(); return in.isEmpty() ? null : in.get(rnd.nextInt(in.size())); }
			var up = up(); Vec3 at = up.isEmpty() || rnd.nextInt(3) == 0 ? phase == Phase.ESCAPE ? new Vec3(arena.cx + 30, Field.Y, 0) : aim() : up.get(rnd.nextInt(up.size())).position(); return close(at, 8);
		}
		if (mine(b)) return aim();
		if (phase == Phase.LOOT && carried.containsKey(b.getUUID())) return close(vans.getFirst().position(), 2);
		if (phase == Phase.LOOT && !loose.isEmpty()) return loose.get(Math.floorMod(b.getId(), loose.size()));
		if (phase == Phase.ESCAPE) return exit();
		return close(phase == Phase.DRILL ? aim().add(0, 0, 4) : aim(), 7);
	}
	@Override public void think(ServerPlayer b, Bots.Mind m) {
		if (side(b) != THIEF) { if (astray(b) && m.goal != null && (Math.abs(m.goal.x - arena.cx) > 25 || m.goal.z > -8)) { Vec3 in = goal(b, m); if (in != null) m.go(in); } return; }
		boolean work = mine(b) && phase != Phase.ENTER && b.position().distanceTo(aim()) < 2; act(b, work); m.still = work;
		if (phase != Phase.ESCAPE || b.isPassenger()) return;
		// Se sube con quien conduzca; si no queda nadie que conduzca, lo coge un bot
		for (Vehicle v : vans) if (!v.isRemoved() && v.distanceTo(b) < 4 && v.getPassengers().size() < v.kind.seats().length && (v.getControllingPassenger() != null || !human())) { b.startRiding(v); return; }
		Vehicle v = vans.stream().filter(o -> !o.isRemoved() && o.getPassengers().size() < o.kind.seats().length && o.getX() < exit().x - 20).min(Comparator.comparingDouble(o -> o.distanceTo(b))).orElse(null);
		if (v != null && v.pace() < .1 && now() - since < 700) m.go(v.position());
	}

	@Override void board() {
		if (out == null) return;
		var l = new ArrayList<String>(); l.add(lives + "  Refuerzos"); if (phase.ordinal() >= 3) l.add(saved + "/" + total + "  Bolsas");
		thieves().stream().sorted(Comparator.comparingInt(p -> -kills.getOrDefault(p.getUUID(), 0))).limit(8).forEach(p -> l.add(kills.getOrDefault(p.getUUID(), 0) + "  " + p.getScoreboardName() + (out.contains(p.getUUID()) ? " · fuera" : "")));
		sendBoard("ATRACO", l);
	}
}
