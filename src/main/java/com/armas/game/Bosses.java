package com.armas.game;

import com.armas.Boss;
import com.armas.Boss.Kind;
import com.armas.Nav;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Cómo pelea cada jefe. Todo golpe fuerte avisa antes, para que se pueda esquivar. */
final class Bosses {
	private static final List<Kind> SMALL = List.of(Kind.CARNICERO, Kind.VIUDA, Kind.CAMPANERO, Kind.PORTERO, Kind.BUZO, Kind.SIAMESES, Kind.TOPO, Kind.TITIRITERO);
	private static final List<Kind> BIG = List.of(Kind.LOCOMOTORA, Kind.COLMENAR, Kind.RELOJERO, Kind.REINA);

	private final Zombies game; private final ServerLevel level; private final RandomSource rnd;
	private final List<Kind> bag = new ArrayList<>();
	private static final class Brain { int next, step, hits; float tank; Vec3 a = Vec3.ZERO, dir = Vec3.ZERO; List<Mob> helpers = new ArrayList<>(); float was = 1; final Map<java.util.UUID, Integer> cut = new HashMap<>(); }
	private final Map<Boss, Brain> brains = new HashMap<>();
	private record Zone(Vec3 at, double r, int until, boolean web) {}
	private final List<Zone> zones = new ArrayList<>();
	private static final class Swarm { Vec3 at; ServerPlayer to; int until; }
	private final List<Swarm> swarms = new ArrayList<>();

	Bosses(Zombies game, ServerLevel level, RandomSource rnd) { this.game = game; this.level = level; this.rnd = rnd; }
	void clear() { brains.clear(); zones.clear(); swarms.clear(); }

	/** Los pequeños no se repiten hasta que han salido todos; los grandes van por orden. */
	Kind pick(int round) {
		if (round % 5 == 0) return BIG.get((round / 5 - 1) % BIG.size());
		if (bag.isEmpty()) { bag.addAll(SMALL); Collections.shuffle(bag); }
		return bag.removeLast();
	}
	/** El que manda en la barra de vida. */
	Boss main() { return brains.keySet().stream().filter(b -> b.isAlive() && b.kind() != Kind.NIDO).max(Comparator.comparingDouble(b -> b.getMaxHealth())).orElse(null); }

	void add(Boss b) {
		Brain m = new Brain(); m.next = game.now() + 60; brains.put(b, m);
		b.guard = (src, n) -> guard(b, m, src, n);
	}
	private boolean behind(Boss b, DamageSource src) { Vec3 v = src.getSourcePosition(); if (v == null) return true; double a = Math.toRadians(b.yBodyRot); Vec3 look = new Vec3(-Math.sin(a), 0, Math.cos(a)); return look.dot(v.subtract(b.position()).multiply(1, 0, 1).normalize()) < .15; }
	private float guard(Boss b, Brain m, DamageSource src, float n) {
		switch (b.kind()) {
			case PORTERO -> { return b.act() == Boss.STUN || behind(b, src) ? n : n * .1f; }
			case TITIRITERO -> { return m.helpers.stream().anyMatch(Mob::isAlive) ? 0 : n; }
			case TOPO -> { return b.act() == Boss.BURIED ? 0 : n; }
			case LOCOMOTORA -> { return b.act() == Boss.STUN ? n * 1.7f : n * .5f; }
			case COLMENAR -> { return m.helpers.stream().anyMatch(Mob::isAlive) ? n * .25f : n * 1.2f; }
			case BUZO -> {
				if (m.hits == 0 && behind(b, src)) {
					m.tank += n;
					if (m.tank > b.getMaxHealth() * .18f) { m.hits = 1; float boom = b.getMaxHealth() * .3f; blast(b.position().add(0, 1.4, 0)); for (ServerPlayer p : game.fighters()) if (p.distanceTo(b) < 3) hit(b, p, 5); return n + boom; }
				}
				return n;
			}
			default -> { return n; }
		}
	}
	void dead(Mob z) {
		if (!(z instanceof Boss b)) return;
		Brain m = brains.remove(b); if (m == null) return;
		if (b.kind() == Kind.NIDO) { dust(ParticleTypes.ITEM_SLIME, b.position().add(0, .6, 0), 30, .5); return; }
		dust(ParticleTypes.LARGE_SMOKE, b.position().add(0, b.kind().h / 2, 0), 40, .7); sound(b.position(), SoundEvents.WITHER_DEATH, .7f, 1.4f);
		for (Mob h : m.helpers) if (h instanceof Boss) h.kill(level);
		if (b.kind() == Kind.SIAMESES) for (int i = -1; i <= 1; i += 2) { Boss h = game.summon(Kind.MITAD, b.position().add(i * .4, 0, 0), b.getMaxHealth() * .3, b.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * .65); shove(h, new Vec3(i * .5, .35, rnd.nextFloat() - .5)); }
	}

	// ---- utilidades ----
	private void sound(Vec3 at, SoundEvent s, float volume, float pitch) { level.playSound(null, at.x, at.y, at.z, s, SoundSource.HOSTILE, volume, pitch); }
	private void dust(ParticleOptions o, Vec3 at, int n, double r) { level.sendParticles(o, at.x, at.y, at.z, n, r, r * .6, r, .02); }
	private void ring(ParticleOptions o, Vec3 at, double r) { int n = (int) (r * 7); for (int i = 0; i < n; i++) level.sendParticles(o, at.x + Math.cos(i * 2 * Math.PI / n) * r, at.y + .12, at.z + Math.sin(i * 2 * Math.PI / n) * r, 1, 0, 0, 0, 0); }
	private void line(ParticleOptions o, Vec3 a, Vec3 b, double gap) { Vec3 d = b.subtract(a); int n = Math.max(1, (int) (d.length() / gap)); for (int i = 0; i <= n; i++) { Vec3 v = a.add(d.scale(i / (double) n)); level.sendParticles(o, v.x, v.y, v.z, 1, .03, .03, .03, 0); } }
	private Vec3 reach(Vec3 from, Vec3 dir, double far) { Vec3 a = from.add(0, .6, 0); return level.clip(new ClipContext(a, a.add(dir.scale(far)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty())).getLocation().subtract(0, .6, 0); }
	private static double off(Vec3 p, Vec3 a, Vec3 b) { Vec3 d = b.subtract(a).multiply(1, 0, 1), v = p.subtract(a).multiply(1, 0, 1); double t = Math.clamp(v.dot(d) / Math.max(.01, d.lengthSqr()), 0, 1); return v.distanceTo(d.scale(t)); }
	private void hit(Boss b, ServerPlayer p, double times) { p.hurtServer(level, level.damageSources().mobAttack(b), (float) (times * game.sting())); }
	private static void shove(net.minecraft.world.entity.Entity e, Vec3 v) { e.setDeltaMovement(v); if (e instanceof ServerPlayer p) p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p)); }
	private void blast(Vec3 at) { level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 4, .8, .5, .8, 0); sound(at, SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 1.1f); }
	private void face(Boss b, Vec3 to) { Vec3 d = to.subtract(b.position()); float y = (float) Math.toDegrees(Math.atan2(-d.x, d.z)); b.setYRot(y); b.setYHeadRot(y); b.setYBodyRot(y); }
	private static final ParticleOptions DIRT = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState()), WEB = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBWEB.defaultBlockState()), ROOT = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MANGROVE_ROOTS.defaultBlockState());

	void tick(List<ServerPlayer> players, int now) {
		brains.keySet().removeIf(b -> b.isRemoved() || !b.isAlive());
		for (var e : List.copyOf(brains.entrySet())) {
			Boss b = e.getKey(); Brain m = e.getValue();
			ServerPlayer near = players.stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(b))).orElse(null); if (near == null) return;
			move(b, m, near, near.distanceTo(b), b.hasLineOfSight(near), players, now, now - m.next);
		}
		zones.removeIf(z -> now >= z.until);
		if (now % 5 == 0) for (Zone z : zones) {
			dust(z.web ? WEB : ParticleTypes.SNEEZE, z.at.add(0, z.web ? .15 : .9, 0), z.web ? 8 : 12, z.r * .5);
			for (ServerPlayer p : players) if (p.position().distanceTo(z.at) < z.r) { if (z.web) p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 2, false, false)); else if (now % 20 == 0) p.hurtServer(level, level.damageSources().magic(), 2); }
		}
		for (Swarm s : List.copyOf(swarms)) {
			if (now >= s.until || !s.to.isAlive()) { swarms.remove(s); continue; }
			Vec3 d = s.to.getEyePosition().subtract(0, .3, 0).subtract(s.at); s.at = s.at.add(d.normalize().scale(.21)); // andando no te libras; corriendo sí
			dust(ParticleTypes.WAX_ON, s.at, 3, .22); if (now % 12 == 0) sound(s.at, SoundEvents.BEE_LOOP_AGGRESSIVE, .5f, 1.5f);
			if (d.length() < .9) { swarms.remove(s); s.to.hurtServer(level, level.damageSources().magic(), 3); }
		}
	}

	private void calm(Boss b, Brain m, int now, int rest) { b.act(Boss.CALM); m.step = 0; m.next = now + rest; }

	/** t: ticks desde que le toca atacar (negativo, aún descansa). */
	private void move(Boss b, Brain m, ServerPlayer near, double d, boolean sees, List<ServerPlayer> players, int now, int t) {
		switch (b.kind()) {
			// Un gancho que te arrastra hasta él
			case CARNICERO -> {
				if (m.step == 0) { if (t >= 0 && sees && d > 2.6 && d < 17) { m.step = 1; m.next = now; b.act(Boss.WARN); sound(b.position(), SoundEvents.CHAIN_PLACE, 1.6f, .6f); } return; }
				b.getNavigation().stop();
				if (t < 10) { face(b, near.position()); m.dir = near.getEyePosition().subtract(b.getEyePosition()).normalize(); m.a = b.getEyePosition().add(m.dir.scale(17)); }
				if (t < 18) { if (t % 2 == 0) line(ParticleTypes.CRIT, b.getEyePosition(), m.a, .8); return; }
				if (t == 18) { b.act(Boss.STRIKE); sound(b.position(), SoundEvents.TRIDENT_THROW.value(), 1.4f, .7f); Vec3 end = level.clip(new ClipContext(b.getEyePosition(), m.a, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b)).getLocation(); line(ParticleTypes.ENCHANTED_HIT, b.getEyePosition(), end, .35);
					for (ServerPlayer p : players) if (off(p.position(), b.position(), end) < .9 && Math.abs(p.getY() - b.getY()) < 2.5) { hit(b, p, 3); Vec3 v = b.position().subtract(p.position()); shove(p, v.normalize().scale(Math.min(2.2, .35 + v.length() * .16)).add(0, .3, 0)); sound(p.position(), SoundEvents.CHAIN_HIT, 1.5f, .8f); break; } }
				if (t > 30) calm(b, m, now, 130);
			}
			// Salta sobre ti y deja la zona llena de tela
			case VIUDA -> {
				if (m.step == 0) { if (t >= 0 && sees && d < 14 && b.onGround()) { m.step = 1; m.next = now; b.act(Boss.WARN); m.a = near.position(); sound(b.position(), SoundEvents.SPIDER_AMBIENT, 1.6f, .6f); } return; }
				if (t < 14) { b.getNavigation().stop(); face(b, m.a); if (t % 3 == 0) ring(ParticleTypes.CLOUD, m.a, 2.4); return; }
				if (t == 14) { b.act(Boss.STRIKE); Vec3 v = m.a.subtract(b.position()); b.setDeltaMovement(v.x * .09, .52, v.z * .09); return; }
				if (t > 18 && (b.onGround() || t > 45)) { zones.add(new Zone(b.position(), 2.8, now + 130, true)); sound(b.position(), SoundEvents.SLIME_BLOCK_PLACE, 1.6f, .6f); dust(WEB, b.position().add(0, .3, 0), 50, 1.4); for (ServerPlayer p : players) if (p.distanceTo(b) < 2.4) hit(b, p, 4); calm(b, m, now, 100); }
			}
			// Cada campanada acelera a los suyos
			case CAMPANERO -> {
				if (m.step == 0) { if (t >= 0 && d < 24) { m.step = 1; m.next = now; b.act(Boss.WARN); } return; }
				b.getNavigation().stop(); if (t < 22) { if (t % 4 == 0) ring(ParticleTypes.NOTE, b.position().add(0, 2.4, 0), .9); return; }
				if (t == 22) { b.act(Boss.STRIKE); sound(b.position(), SoundEvents.BELL_BLOCK, 4, .5f); sound(b.position(), SoundEvents.BELL_RESONATE, 2, .8f); for (Mob z : game.horde()) if (z != b && z.distanceTo(b) < 15) { z.addEffect(new MobEffectInstance(MobEffects.SPEED, 90, 1, false, false)); dust(ParticleTypes.ANGRY_VILLAGER, z.getEyePosition(), 2, .2); } for (ServerPlayer p : players) if (p.distanceTo(b) < 5) { p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1, false, false)); hit(b, p, 2); } }
				if (t < 34 && t > 22) ring(ParticleTypes.CLOUD, b.position(), (t - 22) * 1.1); if (t > 36) calm(b, m, now, 170);
			}
			// Embiste con la puerta por delante; al terminar enseña la espalda
			case PORTERO -> {
				if (m.step == 0) { if (t >= 0 && sees && d > 3 && d < 12) { m.step = 1; m.next = now; b.act(Boss.WARN); m.hits = 0; sound(b.position(), SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, 1.4f, .6f); } return; }
				b.getNavigation().stop();
				if (t < 16) { face(b, near.position()); m.dir = near.position().subtract(b.position()).multiply(1, 0, 1).normalize(); return; }
				if (t == 16) b.act(Boss.STRIKE);
				if (t < 34 && b.act() == Boss.STRIKE) { b.setDeltaMovement(m.dir.x * .5, b.getDeltaMovement().y, m.dir.z * .5); for (ServerPlayer p : players) if (m.hits == 0 && p.distanceTo(b) < 1.9) { m.hits = 1; hit(b, p, 5); shove(p, m.dir.scale(1.1).add(0, .35, 0)); sound(b.position(), SoundEvents.ANVIL_LAND, .8f, .7f); } if (b.horizontalCollision) m.next = now - 34; return; }
				if (b.act() != Boss.STUN) b.act(Boss.STUN); if (t > 75) calm(b, m, now, 110);
			}
			// Va dejando gas; su bombona es la debilidad
			case BUZO -> { if (m.hits == 0 && t >= 0 && d < 16) { zones.add(new Zone(b.position(), 2.7, now + 150, false)); sound(b.position(), SoundEvents.FIRE_EXTINGUISH, .8f, .6f); m.next = now + 95; } if (now % 30 == 0) sound(b.position(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.2f, .6f); if (m.tank > 0 && m.hits == 0 && now % 3 == 0) { double a = Math.toRadians(b.yBodyRot); dust(ParticleTypes.CLOUD, b.position().add(Math.sin(a) * .6, 1.6, -Math.cos(a) * .6), 2, .05); } }
			// Bajo tierra no se le puede dar, pero se ve por dónde va
			case TOPO -> {
				if (m.step == 0) { if (t >= 0 && d > 3.5 && d < 26) { m.step = 1; m.next = now; b.act(Boss.BURIED); m.a = b.position(); b.setInvisible(true); dust(DIRT, b.position(), 50, .6); sound(b.position(), SoundEvents.ROOTED_DIRT_BREAK, 2, .5f); } return; }
				b.getNavigation().stop(); b.setDeltaMovement(0, 0, 0);
				if (t < 44) { Vec3 v = near.position().subtract(m.a); if (near.onGround()) m.a = m.a.add(v.normalize().scale(Math.min(v.length(), .45))); if (t % 2 == 0) dust(DIRT, m.a.add(0, .1, 0), 7, .3); if (t % 8 == 0) sound(m.a, SoundEvents.ROOTED_DIRT_STEP, 1.5f, .5f); return; }
				if (t < 62) { if (t % 3 == 0) ring(ParticleTypes.FLAME, m.a, 2.3); return; }
				if (t == 62) { var c = Nav.of(level).cell(m.a); Vec3 v = c == null ? m.a : Vec3.atBottomCenterOf(c); b.teleportTo(v.x, v.y, v.z); b.setInvisible(false); b.act(Boss.STRIKE); dust(DIRT, v.add(0, .5, 0), 90, 1.1); sound(v, SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 1.4f); for (ServerPlayer p : players) if (p.position().distanceTo(v) < 2.4) { hit(b, p, 6); shove(p, new Vec3(0, .75, 0)); } }
				if (t > 85) calm(b, m, now, 120);
			}
			// Intocable mientras le queden marionetas
			case TITIRITERO -> {
				m.helpers.removeIf(h -> !h.isAlive());
				if (m.step == 1 && m.helpers.isEmpty()) { m.step = 0; m.next = now + 220; b.act(Boss.STUN); }
				else if (m.helpers.isEmpty() && t >= 0 && m.hits < 3) { m.hits++; b.act(Boss.STRIKE); sound(b.position(), SoundEvents.EVOKER_PREPARE_SUMMON, 1.5f, .8f); var cells = Nav.of(level).around(b.position(), 5); for (int i = 0; i < 3 && !cells.isEmpty(); i++) { Mob z = game.puppet(Vec3.atBottomCenterOf(cells.get(rnd.nextInt(cells.size())))); if (z != null) m.helpers.add(z); } m.step = 1; }
				if (now % 4 == 0) for (Mob h : m.helpers) line(ParticleTypes.END_ROD, b.position().add(0, 2.5, 0), h.position().add(0, h.getBbHeight() + .3, 0), 1.1);
				if (d < 6 && m.step == 1 && now % 10 == 0) { Vec3 v = b.position().subtract(near.position()).normalize().scale(6).add(b.position()); b.getNavigation().moveTo(v.x, v.y, v.z, 1.2); }
			}
			// Embestida en línea recta: si choca, queda a tu merced
			case LOCOMOTORA -> {
				if (now % 6 == 0) dust(ParticleTypes.LARGE_SMOKE, b.position().add(0, 2.9, 0), 2, .1);
				if (m.step == 0) { if (t >= 0 && sees && d > 3 && d < 26) { m.step = 1; m.next = now; m.hits = 0; b.act(Boss.WARN); sound(b.position(), SoundEvents.GHAST_WARN, 1.4f, .5f); } return; }
				b.getNavigation().stop();
				if (t < 22) { face(b, near.position()); m.dir = near.position().subtract(b.position()).multiply(1, 0, 1).normalize(); m.a = reach(b.position(), m.dir, 24); }
				if (t < 30) { if (t % 3 == 0) line(ParticleTypes.FLAME, b.position().add(0, .15, 0), m.a.add(0, .15, 0), .6); return; }
				if (t == 30) { b.act(Boss.STRIKE); sound(b.position(), SoundEvents.RAVAGER_ROAR, 2, .6f); }
				if (b.act() == Boss.STRIKE) {
					b.setDeltaMovement(m.dir.x * .72, Math.min(0, b.getDeltaMovement().y), m.dir.z * .72); dust(ParticleTypes.CAMPFIRE_COSY_SMOKE, b.position().add(0, .4, 0), 2, .2);
					for (ServerPlayer p : players) if (p.distanceTo(b) < 2 && now % 6 == 0) { hit(b, p, 9); shove(p, new Vec3(-m.dir.z, .45, m.dir.x).scale(rnd.nextBoolean() ? .8 : -.8).multiply(1, 0, 1).add(0, .4, 0)); }
					if (t > 32 && b.horizontalCollision) { b.act(Boss.STUN); m.next = now - 100; blast(b.position().add(m.dir).add(0, 1, 0)); } else if (t > 70) calm(b, m, now, 100);
					return;
				}
				if (now % 6 == 0) dust(ParticleTypes.CRIT, b.position().add(0, 2.8, 0), 5, .4); if (t > 185) calm(b, m, now, 90);
			}
			// Nidos que lo protegen y enjambres que persiguen
			case COLMENAR -> {
				m.helpers.removeIf(h -> !h.isAlive());
				if (m.helpers.isEmpty() && now >= m.step) {
					if (m.step == 0 || m.hits < 3) { m.hits++; var cells = Nav.of(level).around(b.position(), 11).stream().map(c -> Vec3.atBottomCenterOf(c)).filter(v -> v.distanceTo(b.position()) > 4).toList(); for (int i = 0; i < 3 && !cells.isEmpty(); i++) { Boss n = game.summon(Kind.NIDO, cells.get(rnd.nextInt(cells.size())), b.getMaxHealth() * .07, 0); n.setNoAi(true); n.setGlowingTag(true); m.helpers.add(n); } sound(b.position(), SoundEvents.BEEHIVE_EXIT, 2, .5f); }
					m.step = Integer.MAX_VALUE;
				}
				if (m.helpers.isEmpty() && m.step == Integer.MAX_VALUE) { m.step = now + 340; b.act(Boss.STUN); } else if (!m.helpers.isEmpty() && b.act() == Boss.STUN) b.act(Boss.CALM);
				if (now % 5 == 0) for (Mob h : m.helpers) line(ParticleTypes.WAX_ON, h.position().add(0, .8, 0), b.position().add(0, 1.8, 0), 1.3);
				if (b.act() == Boss.STRIKE && t > -90) b.act(Boss.CALM);
				if (t >= 0 && d < 24 && swarms.size() < 4) { m.next = now + 110; b.act(Boss.STRIKE); sound(b.position(), SoundEvents.BEE_LOOP_AGGRESSIVE, 2, .7f); for (int i = 0; i < Math.min(3, players.size()); i++) { Swarm s = new Swarm(); s.at = b.position().add(0, 2, 0); s.to = players.get(rnd.nextInt(players.size())); s.until = now + 130; swarms.add(s); } }
			}
			// Dos agujas que barren el suelo: se saltan
			case RELOJERO -> {
				if (now % 20 == 0) sound(b.position(), SoundEvents.NOTE_BLOCK_HAT.value(), 1.5f, now % 40 == 0 ? .8f : 1.1f);
				if (m.step == 0) { if (t >= 0 && d < 11) { m.step = rnd.nextBoolean() ? 1 : -1; m.next = now; b.act(Boss.WARN); sound(b.position(), SoundEvents.BELL_BLOCK, 3, .6f); } return; }
				b.getNavigation().stop(); b.setDeltaMovement(0, Math.min(0, b.getDeltaMovement().y), 0);
				if (t < 30) { if (t % 5 == 0) ring(ParticleTypes.END_ROD, b.position(), 9); return; }
				if (t == 30) b.act(Boss.STRIKE);
				double angle = (t - 30) * .055 * m.step * (1 + (1 - b.getHealth() / b.getMaxHealth()) * .5);
				for (int k = 0; k < 2; k++) {
					double a = angle + k * Math.PI * .8, far = k == 0 ? 9 : 6; Vec3 v = new Vec3(Math.cos(a), 0, Math.sin(a)), end = b.position().add(v.scale(far));
					line(k == 0 ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.FLAME, b.position().add(0, .25, 0), end.add(0, .25, 0), .45);
					for (ServerPlayer p : players) if (p.getY() - b.getY() < .45 && p.position().distanceTo(b.position()) > 1 && off(p.position(), b.position(), end) < .45 && now >= m.cut.getOrDefault(p.getUUID(), 0)) { m.cut.put(p.getUUID(), now + 20); hit(b, p, 5); shove(p, new Vec3(0, .4, 0)); }
				}
				if (t > 210) calm(b, m, now, 150);
			}
			// Raíces en línea recta que brotan tras un aviso
			case REINA -> {
				float k = b.getHealth() / b.getMaxHealth(); if (m.was > .66f && k <= .66f || m.was > .33f && k <= .33f) { for (int i = 0; i < 4; i++) game.puppet(b.position()); sound(b.position(), SoundEvents.RAVAGER_ROAR, 2, 1.3f); } m.was = k;
				if (m.step == 0) { if (t >= 0 && d < 18) { m.step = 1; m.next = now; b.act(Boss.WARN); m.dir = near.position().subtract(b.position()).multiply(1, 0, 1).normalize(); m.a = b.position(); sound(b.position(), SoundEvents.MANGROVE_ROOTS_BREAK, 2, .5f); } return; }
				b.getNavigation().stop(); int n = k < .5f ? 7 : 5;
				if (t < 24 && t % 3 == 0 || t == 24) for (int i = 0; i < n; i++) {
					Vec3 v = m.dir.yRot((float) (i * 2 * Math.PI / n)), end = reach(m.a, v, 15);
					if (t < 24) { line(DIRT, m.a.add(0, .1, 0), end.add(0, .1, 0), .7); continue; }
					for (double h = .2; h < 2; h += .6) line(ROOT, m.a.add(0, h, 0), end.add(0, h, 0), .5);
					for (ServerPlayer p : players) if (p.position().distanceTo(m.a) > .8 && off(p.position(), m.a, end) < .85 && Math.abs(p.getY() - m.a.y) < 1.8) { hit(b, p, 6); p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 45, 3, false, false)); }
				}
				if (t == 24) { b.act(Boss.STRIKE); sound(m.a, SoundEvents.MANGROVE_ROOTS_PLACE, 3, .4f); sound(m.a, SoundEvents.GENERIC_EXPLODE.value(), .8f, .6f); }
				if (t > 40) calm(b, m, now, k < .5f ? 65 : 95);
			}
			default -> {}
		}
	}
}
