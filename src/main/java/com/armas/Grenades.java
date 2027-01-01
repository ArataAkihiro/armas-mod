package com.armas;

import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Granadas en el aire y zonas de humo o fuego. Todo en el servidor. */
public final class Grenades {
	private static final class Live { ItemEntity e; String kind; ServerPlayer owner; int fuse; }
	private static final class Area { ServerLevel level; Vec3 at; boolean fire; ServerPlayer owner; int left; }
	private static final List<Live> LIVE = new ArrayList<>();
	private static final List<Area> AREAS = new ArrayList<>();

	public static void clear() { LIVE.forEach(l -> l.e.discard()); LIVE.clear(); AREAS.clear(); }
	// Para las pruebas
	public static int flying() { return LIVE.size(); }
	public static int areas() { return AREAS.size(); }

	/** Tecla rápida: lanza la primera que tengas, sin cambiar de arma. */
	static void quick(ServerPlayer p) {
		ItemStack held = p.getMainHandItem();
		if (held.getItem() instanceof ThrowItem) { toss(p, held); return; }
		for (int i = 6; i < 9; i++) if (p.getInventory().getItem(i).getItem() instanceof ThrowItem) { toss(p, p.getInventory().getItem(i)); return; }
	}

	static void toss(ServerPlayer p, ItemStack s) {
		if (!(s.getItem() instanceof ThrowItem t) || !p.isAlive() || p.isSpectator() || p.getCooldowns().isOnCooldown(s) || Vehicle.busy(p) || Game.active() && !Game.current().canFight(p)) return;
		p.getCooldowns().addCooldown(s, 16);
		ItemStack one = new ItemStack(s.getItem());
		one.set(Armas.LIVE, true);
		Vec3 dir = p.getLookAngle(), from = p.getEyePosition().add(dir.scale(.4));
		Live l = new Live();
		l.e = new ItemEntity(p.level(), from.x, from.y - .1, from.z, one);
		l.e.setNeverPickUp(); l.e.setThrower(p);
		l.e.setDeltaMovement(dir.scale(1.05).add(0, .16, 0).add(p.getDeltaMovement().multiply(1, 0, 1)));
		l.kind = t.id; l.owner = p; l.fuse = t.id.equals("aturdidora") ? 32 : t.id.equals("molotov") ? 80 : 48;
		p.level().addFreshEntity(l.e);
		LIVE.add(l);
		s.shrink(1);
		if (p.getMainHandItem().isEmpty()) for (int i : new int[] {0, 1, 2, 5}) if (!p.getInventory().getItem(i).isEmpty()) { Inv.select(p, i); break; }
		sound(p.level(), from, SoundEvents.SPLASH_POTION_THROW, .6f, .8f);
	}

	static void sound(ServerLevel l, Vec3 at, SoundEvent s, float volume, float pitch) { l.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch); }

	static void tick(MinecraftServer server) {
		for (Live l : List.copyOf(LIVE)) {
			boolean land = l.kind.equals("molotov") && (l.e.onGround() || l.e.horizontalCollision);
			if (!l.e.isAlive()) { LIVE.remove(l); continue; }
			if (--l.fuse > 0 && !land) continue;
			LIVE.remove(l);
			ServerLevel level = (ServerLevel) l.e.level();
			Vec3 at = l.e.position().add(0, .3, 0);
			l.e.discard();
			switch (l.kind) {
				case "granada" -> blast(level, at, 6.5, 26, l.owner, "granada");
				case "humo" -> { area(level, at, false, l.owner, 300); sound(level, at, SoundEvents.FIRE_EXTINGUISH, 1.5f, .6f); }
				case "molotov" -> { area(level, at, true, l.owner, 150); sound(level, at, SoundEvents.GLASS_BREAK, 1.5f, .8f); }
				default -> flash(level, at);
			}
		}
		for (Area a : AREAS) {
			a.left--;
			if (!a.fire) { if (a.left % 4 == 0) a.level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, a.at.x, a.at.y + 1, a.at.z, 44, 1.6, 1, 1.6, .003); continue; }
			if (a.left % 3 == 0) a.level.sendParticles(ParticleTypes.FLAME, true, true, a.at.x, a.at.y, a.at.z, 14, 1.4, .15, 1.4, .02);
			if (a.left % 20 == 0) sound(a.level, a.at, SoundEvents.FIRE_AMBIENT, 1, 1);
			if (a.left % 10 == 0) for (LivingEntity e : near(a.level, a.at, 3.2)) if (Math.abs(e.getY() - a.at.y) < 1.8) hurt(a.level, e, a.owner, a.level.damageSources().source(DamageTypes.IN_FIRE, a.owner), 3, "molotov");
		}
		AREAS.removeIf(a -> a.left <= 0);
	}
	/** Lo que debería evitar: una granada a punto de estallar o un fuego. */
	static Vec3 threat(ServerPlayer p) {
		for (Live l : LIVE) if (!l.kind.equals("humo") && l.e.level() == p.level() && l.e.position().distanceTo(p.position()) < 6.5 && l.fuse < 40) return l.e.position();
		for (Area a : AREAS) if (a.fire && a.level == p.level() && a.at.distanceTo(p.position()) < 4) return a.at;
		return null;
	}
	/** Inclinación con la que una granada cae en ese punto; 99 si no hay arco libre. */
	static float arc(ServerPlayer p, Vec3 to, float yaw) {
		float best = 99; double miss = 2.6; Vec3 eye = p.getEyePosition(), still = p.getDeltaMovement().multiply(1, 0, 1);
		for (float pitch = 12; pitch >= -58; pitch -= 3.5f) {
			Vec3 dir = Vec3.directionFromRotation(pitch, yaw), at = eye.add(dir.scale(.4)).add(0, -.1, 0), v = dir.scale(1.05).add(0, .16, 0).add(still);
			for (int i = 0; i < 44; i++) {
				v = v.add(0, -.04, 0); Vec3 next = at.add(v);
				var hit = p.level().clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)); at = hit.getLocation();
				if (hit.getType() != HitResult.Type.MISS) break;
				v = v.scale(.98);
			}
			double d = at.distanceTo(to); if (d < miss) { miss = d; best = pitch; }
		}
		return best;
	}
	/** Si el humo tapa la vista entre dos puntos. */
	static boolean smoky(ServerLevel l, Vec3 a, Vec3 b) {
		for (Area q : AREAS) if (!q.fire && q.level == l && q.left < 290) { Vec3 c = q.at.add(0, 1, 0), d = b.subtract(a); double t = Math.clamp(c.subtract(a).dot(d) / Math.max(.01, d.lengthSqr()), 0, 1); if (a.add(d.scale(t)).distanceTo(c) < 2.6) return true; }
		return false;
	}
	private static void area(ServerLevel l, Vec3 at, boolean fire, ServerPlayer owner, int ticks) { Area a = new Area(); a.level = l; a.at = at; a.fire = fire; a.owner = owner; a.left = ticks; AREAS.add(a); }

	private static List<LivingEntity> near(ServerLevel l, Vec3 at, double r) { return l.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, r * 2, r * 2, r * 2), e -> e.isAlive() && !e.isSpectator() && e.position().distanceTo(at) < r); }
	private static boolean sees(ServerLevel l, Vec3 at, LivingEntity e) {
		for (double h : new double[] {.2, .9}) if (l.clip(new ClipContext(at, e.position().add(0, e.getBbHeight() * h, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS) return true;
		return false;
	}
	/** Atropellos y vehículos que estallan. */
	static boolean harm(ServerLevel l, LivingEntity e, ServerPlayer by, float amount, String weapon) {
		float before = e.getHealth(); hurt(l, e, by, by == null ? l.damageSources().generic() : l.damageSources().playerAttack(by), amount, weapon);
		return e.getHealth() < before;
	}
	private static void hurt(ServerLevel l, LivingEntity e, Entity owner, net.minecraft.world.damagesource.DamageSource src, float amount, String weapon) {
		Combat.weapon = weapon; Combat.lastHead = false;
		try {
			boolean ok = e.hurtServer(l, src, e instanceof ServerPlayer ? amount : amount * Combat.bonus);
			if (ok && owner instanceof ServerPlayer p && p != e) { Stats.add(p, Stats.DAMAGE, Math.round(amount * 5)); if (ServerPlayNetworking.canSend(p, Net.Hit.TYPE)) ServerPlayNetworking.send(p, new Net.Hit(e.isAlive() ? 0 : 2)); }
		} finally { Combat.weapon = ""; }
	}

	/** Explosión: daña según la distancia y solo a quien no esté a cubierto. No rompe el mapa. */
	public static void blast(ServerLevel l, Vec3 at, double radius, float damage, Entity owner, String weapon) {
		l.sendParticles(ParticleTypes.EXPLOSION, true, true, at.x, at.y, at.z, 6, radius / 5, radius / 6, radius / 5, 0);
		l.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, at.x, at.y, at.z, 24, radius / 4, .6, radius / 4, .03);
		sound(l, at, SoundEvents.GENERIC_EXPLODE.value(), 4, 1);
		var scene = com.armas.game.Game.active() ? com.armas.game.Game.current().scene() : null; if (scene != null) scene.blast(at, radius, owner instanceof ServerPlayer p ? p : null);
		for (Vehicle v : l.getEntitiesOfClass(Vehicle.class, AABB.ofSize(at, radius * 2, radius * 2, radius * 2))) v.damage((float) Math.max(0, damage * 3 * (1 - .7 * v.position().distanceTo(at) / radius)), owner instanceof ServerPlayer p ? p : null);
		for (LivingEntity e : near(l, at, radius)) if (e != owner && sees(l, at, e) || e == owner && owner instanceof ServerPlayer) hurt(l, e, owner, l.damageSources().explosion(owner, owner), (float) (damage * (1 - .8 * e.position().distanceTo(at) / radius)) * (e == owner ? .6f : 1), weapon);
	}

	private static void flash(ServerLevel l, Vec3 at) {
		l.sendParticles(ParticleTypes.EXPLOSION, true, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		sound(l, at, SoundEvents.FIREWORK_ROCKET_BLAST, 4, 1.6f);
		for (LivingEntity e : near(l, at, 15)) {
			if (!sees(l, at, e)) continue;
			double d = e.getEyePosition().distanceTo(at);
			if (e instanceof ServerPlayer p) {
				double facing = p.getLookAngle().dot(at.subtract(p.getEyePosition()).normalize());
				int ticks = (int) ((facing > .2 ? 80 : 22) * (1 - d / 20));
				Bots.dazzle(p, ticks);
				if (ServerPlayNetworking.canSend(p, Net.Flash.TYPE)) ServerPlayNetworking.send(p, new Net.Flash(ticks));
			} else if (e instanceof Mob) e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 6, false, false));
		}
	}
}
