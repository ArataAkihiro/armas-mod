package com.armas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Todo el combate se decide en el servidor: cadencia, munición, trayectoria y daño. */
public final class Combat {
	public static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, Armas.id("bullet"));
	/** Las distancias en Minecraft son cortas: balas más lentas para que la caída y el tiempo de vuelo se noten. */
	private static final double SPEED_SCALE = 1 / 3.0;
	private static final double GRAVITY = 9.8 / 400;

	/** Si el último impacto fue en la cabeza; los modos lo consultan durante el daño. */
	public static boolean lastHead;

	private static final class Bullet {
		ServerPlayer owner; ServerLevel level; GunStats gun; Vec3 pos, vel; double travelled; float rangeFactor; int life, power;
	}
	private static final class State { double nextShot; int reloadEnd = -1; ItemStack reloading = ItemStack.EMPTY; }

	private static final List<Bullet> BULLETS = new ArrayList<>();
	private static final Map<UUID, State> STATES = new HashMap<>();

	static void clear() { BULLETS.clear(); STATES.clear(); }
	static void forget(ServerPlayer p) { STATES.remove(p.getUUID()); }
	private static State state(ServerPlayer p) { return STATES.computeIfAbsent(p.getUUID(), k -> new State()); }

	static void fire(ServerPlayer p, Net.Fire shot) {
		ItemStack stack = p.getMainHandItem();
		if (!(stack.getItem() instanceof GunItem gun) || !p.isAlive() || p.isSpectator()) return;
		if (!Float.isFinite(shot.yaw()) || !Float.isFinite(shot.pitch())) return;
		State st = state(p);
		int now = p.level().getServer().getTickCount();
		// Margen de 3 ticks: por internet los disparos llegan agrupados.
		if (st.reloadEnd >= 0 || GunItem.ammo(stack) <= 0 || st.nextShot > now + 3) return;
		GunStats g = gun.stats;
		st.nextShot = Math.max(st.nextShot, now - 1) + g.interval() * 20;
		stack.set(Armas.AMMO, GunItem.ammo(stack) - 1);

		ServerLevel level = p.level();
		boolean silenced = GunItem.has(stack, "silencer") || g.id().equals("vss");
		double moving = p.getDeltaMovement().horizontalDistance() > .08 || !p.onGround() ? 1.6 : 1;
		double spread = g.pellets() > 1 ? g.spread() * (shot.aiming() ? .8 : 1) : shot.aiming() ? .06 * moving : g.spread() * moving * (p.isCrouching() ? .7 : 1);
		Vec3 eye = p.getEyePosition();
		for (int i = 0; i < g.pellets(); i++) {
			Bullet b = new Bullet();
			b.owner = p; b.level = level; b.gun = g; b.pos = eye; b.life = 60; b.power = stack.getOrDefault(Armas.POWER, 0); b.rangeFactor = silenced ? .85f : 1;
			float yaw = shot.yaw() + (float) (p.getRandom().nextGaussian() * spread * .5);
			float pitch = shot.pitch() + (float) (p.getRandom().nextGaussian() * spread * .5);
			b.vel = Vec3.directionFromRotation(pitch, yaw).scale(g.speed() * SPEED_SCALE / 20);
			if (step(b)) BULLETS.add(b);
		}
		float pitch = switch (g.cls()) { case "sr" -> .62f; case "sg" -> .7f; case "lmg", "dmr" -> .85f; case "ar" -> 1; case "smg" -> 1.25f; default -> 1.35f; };
		sound(level, p, SoundEvents.FIREWORK_ROCKET_BLAST, silenced ? .5f : 5, silenced ? 1.9f : pitch + p.getRandom().nextFloat() * .06f);
		if (!silenced && !g.cls().equals("pistol") && !g.cls().equals("smg")) sound(level, p, SoundEvents.GENERIC_EXPLODE.value(), 1.6f, 1.9f);
	}

	static void sound(ServerLevel level, ServerPlayer p, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	static int reserve(ServerPlayer p, GunItem gun) {
		var ammo = Armas.ITEMS.get("ammo_" + gun.stats.ammo());
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (s.is(ammo)) n += s.getCount(); }
		return n;
	}

	static void reload(ServerPlayer p) {
		ItemStack stack = p.getMainHandItem();
		State st = state(p);
		if (!(stack.getItem() instanceof GunItem gun) || st.reloadEnd >= 0 || GunItem.ammo(stack) >= gun.magSize(stack) || reserve(p, gun) == 0) return;
		st.reloading = stack;
		st.reloadEnd = p.level().getServer().getTickCount() + gun.reloadTicks(stack);
		sound(p.level(), p, SoundEvents.CROSSBOW_QUICK_CHARGE_1.value(), .8f, 1.2f);
	}

	static void tick(MinecraftServer server) {
		BULLETS.removeIf(b -> b.owner.isRemoved() || --b.life < 0 || !step(b));
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State st = state(p);
			if (st.reloadEnd < 0) continue;
			ItemStack stack = p.getMainHandItem();
			if (stack != st.reloading || !p.isAlive()) { st.reloadEnd = -1; continue; }
			if (server.getTickCount() < st.reloadEnd) continue;
			st.reloadEnd = -1;
			GunItem gun = (GunItem) stack.getItem();
			var ammo = Armas.ITEMS.get("ammo_" + gun.stats.ammo());
			int need = gun.magSize(stack) - GunItem.ammo(stack), got = 0;
			for (int i = 0; i < p.getInventory().getContainerSize() && got < need; i++) {
				ItemStack s = p.getInventory().getItem(i);
				if (!s.is(ammo)) continue;
				int take = Math.min(need - got, s.getCount());
				s.shrink(take);
				got += take;
			}
			stack.set(Armas.AMMO, GunItem.ammo(stack) + got);
			sound(p.level(), p, SoundEvents.CROSSBOW_LOADING_END.value(), .8f, 1.3f);
		}
	}

	/** Avanza un tick. Devuelve false cuando la bala ha terminado. */
	private static boolean step(Bullet b) {
		Vec3 to = b.pos.add(b.vel);
		var block = b.level.clip(new ClipContext(b.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.owner));
		Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(b.owner, b.pos, end, new AABB(b.pos, end).inflate(1),
			e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator(), b.pos.distanceToSqr(end));
		if (hit != null && hit.getEntity() instanceof LivingEntity target) {
			// Punto exacto sobre la caja, no la posición de la entidad.
			Vec3 at = target.getBoundingBox().inflate(.05).clip(b.pos, end).orElse(hit.getLocation());
			damage(b, target, at, b.travelled + b.pos.distanceTo(at));
			return false;
		}
		if (block.getType() != HitResult.Type.MISS) {
			b.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, b.level.getBlockState(block.getBlockPos())), end.x, end.y, end.z, 5, .05, .05, .05, .05);
			return false;
		}
		b.travelled += b.vel.length();
		b.pos = to;
		b.vel = b.vel.add(0, -GRAVITY, 0);
		return b.pos.y > b.level.getMinY() - 16;
	}

	private static void damage(Bullet b, LivingEntity target, Vec3 at, double distance) {
		double rel = (at.y - target.getY()) / target.getBbHeight();
		boolean head = at.y >= target.getEyeY() - .22;
		float zone = head ? b.gun.head() : rel < .42 ? .65f : 1;
		double range = b.gun.range() * b.rangeFactor;
		double falloff = distance <= range ? 1 : Math.max(b.gun.pellets() > 1 ? .1 : .5, 1 - (distance - range) / (range * 2));
		float amount = (float) (b.gun.damage() / 5 * zone * falloff * (1 + .75 * b.power));
		lastHead = head;
		boolean hurt = target.hurtServer(b.level, b.level.damageSources().source(BULLET, b.owner), amount);
		b.level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 2, .1, .1, .1, .1);
		if (hurt && ServerPlayNetworking.canSend(b.owner, Net.Hit.TYPE)) ServerPlayNetworking.send(b.owner, new Net.Hit(!target.isAlive() ? 2 : head ? 1 : 0));
	}
}
