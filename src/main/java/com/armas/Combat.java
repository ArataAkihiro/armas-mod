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
	/** Con qué se está haciendo daño ahora mismo, para el aviso de bajas. */
	public static String weapon = "";
	/** Multiplicador contra enemigos que no son jugadores: potenciador de baja instantánea. */
	public static float bonus = 1;

	private static final class Bullet {
		ServerPlayer owner; ServerLevel level; GunStats gun; Vec3 pos, vel; double travelled; float rangeFactor; int life, power;
	}
	private static final class State { double nextShot; int reloadEnd = -1, reloadStart, heard; ItemStack reloading = ItemStack.EMPTY; }

	private static final List<Bullet> BULLETS = new ArrayList<>();
	private static final Map<UUID, State> STATES = new HashMap<>();

	public static void clear() { BULLETS.clear(); STATES.clear(); LATER.clear(); TAIL.clear(); bonus = 1; }
	static void forget(ServerPlayer p) { STATES.remove(p.getUUID()); }
	private static State state(ServerPlayer p) { return STATES.computeIfAbsent(p.getUUID(), k -> new State()); }

	static void fire(ServerPlayer p, Net.Fire shot) {
		ItemStack stack = p.getMainHandItem();
		if (!(stack.getItem() instanceof GunItem gun) || !p.isAlive() || p.isSpectator() || Vehicle.busy(p)) return;
		if (com.armas.game.Game.active() && !com.armas.game.Game.current().canFight(p)) return;
		if (!Float.isFinite(shot.yaw()) || !Float.isFinite(shot.pitch())) return;
		State st = state(p);
		int now = p.level().getServer().getTickCount();
		// Margen de 3 ticks: por internet los disparos llegan agrupados.
		if (st.reloadEnd >= 0 || GunItem.ammo(stack) <= 0 || st.nextShot > now + 3) return;
		GunStats g = gun.stats;
		st.nextShot = Math.max(st.nextShot, now - 1) + g.interval() * 20;
		stack.set(Armas.AMMO, GunItem.ammo(stack) - 1);
		Stats.add(p, Stats.SHOTS, g.pellets());

		ServerLevel level = p.level();
		boolean silenced = GunItem.has(stack, "silencer") || g.id().equals("vss");
		double moving = p.getDeltaMovement().horizontalDistance() > .08 || !p.onGround() ? 1.6 : 1;
		double spread = g.pellets() > 1 ? g.spread() * (shot.aiming() ? .8 : 1) : shot.aiming() ? .06 * moving : g.spread() * moving * (p.getPose() == net.minecraft.world.entity.Pose.SWIMMING ? .5 : p.isCrouching() ? .7 : 1);
		Vec3 eye = p.getEyePosition().add(Stance.shift(p, Stance.lean(p)));
		List<org.joml.Vector3fc> shots = new ArrayList<>();
		for (int i = 0; i < g.pellets(); i++) {
			Bullet b = new Bullet();
			b.owner = p; b.level = level; b.gun = g; b.pos = eye; b.life = 60; b.power = stack.getOrDefault(Armas.POWER, 0); b.rangeFactor = silenced ? .85f : 1;
			float yaw = shot.yaw() + (float) (p.getRandom().nextGaussian() * spread * .5);
			float pitch = shot.pitch() + (float) (p.getRandom().nextGaussian() * spread * .5);
			b.vel = Vec3.directionFromRotation(pitch, yaw).scale(g.speed() * SPEED_SCALE / 20);
			shots.add(b.vel.toVector3f());
			if (step(b)) BULLETS.add(b);
		}
		var trace = new Net.Trace(p.getId(), silenced, g.interval() < .06 ? 3 : g.interval() < .09 ? 2 : 1, shots);
		for (ServerPlayer o : level.players()) if (o.distanceToSqr(p) < 200 * 200 && ServerPlayNetworking.canSend(o, Net.Trace.TYPE)) ServerPlayNetworking.send(o, trace);
		String id = Sounds.shot(g, silenced);
		if (com.armas.game.Game.active()) com.armas.game.Game.current().fired(p, trace, id);
		Bots.heard(p, silenced ? 12 : 55);
		gunshot(level, p, id, silenced, now);
		if (g.cls().equals("sr") || g.id().equals("s1897")) LATER.add(new Later(p, null, Vec3.ZERO, g.cls().equals("sr") ? "bolt" : "pump", .6f, 1, now + 7));
	}

	/** Disparo de una torreta: las bajas cuentan para quien la puso. */
	public static void turret(ServerPlayer owner, LivingEntity from, Vec3 dir) {
		Bullet b = new Bullet();
		b.owner = owner; b.level = (ServerLevel) from.level(); b.gun = ((GunItem) Armas.ITEMS.get("uzi")).stats; b.pos = from.getEyePosition().add(dir.scale(1)); b.life = 20; b.rangeFactor = 1;
		b.vel = dir.scale(b.gun.speed() * SPEED_SCALE / 20);
		var trace = new Net.Trace(from.getId(), false, 1, List.of(b.vel.toVector3f()));
		for (ServerPlayer o : b.level.players()) if (o.distanceToSqr(from) < 200 * 200 && ServerPlayNetworking.canSend(o, Net.Trace.TYPE)) ServerPlayNetworking.send(o, trace);
		b.level.playSound(null, from.getX(), from.getEyeY(), from.getZ(), Sounds.get("shot_smg"), SoundSource.PLAYERS, 3, 1.15f);
		if (step(b)) BULLETS.add(b);
	}

	/** Sonidos que llegan más tarde: el cerrojo, o un disparo lejano. Con to, solo lo oye esa persona. */
	private record Later(ServerPlayer from, ServerPlayer to, Vec3 at, String id, float volume, float pitch, int when) {}
	private static final List<Later> LATER = new ArrayList<>();
	private static final Map<UUID, Integer> TAIL = new HashMap<>();
	private static void play(ServerPlayer to, String id, Vec3 at, float volume, float pitch) {
		to.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.Holder.direct(Sounds.get(id)), SoundSource.PLAYERS, at.x, at.y, at.z, volume, pitch, to.getRandom().nextLong()));
	}
	/** De cerca se oye el golpe seco y el eco del sitio; de lejos llega apagado, grave y con retraso. Quien dispara ya se lo ha oído en su cliente. */
	private static void gunshot(ServerLevel level, ServerPlayer p, String id, boolean silenced, int now) {
		float pitch = .96f + p.getRandom().nextFloat() * .08f; Vec3 at = p.getEyePosition(); boolean echo = !silenced && now - TAIL.getOrDefault(p.getUUID(), -9) > 4, in = echo && Sounds.indoors(p);
		if (echo) TAIL.put(p.getUUID(), now);
		for (ServerPlayer o : level.players()) {
			if (o == p || Bots.is(o)) continue;
			double d = o.getEyePosition().distanceTo(at);
			if (silenced) { if (d < 30) play(o, id, at, .55f, pitch); continue; }
			if (d < 48) { play(o, id, at, 1, pitch); if (echo) play(o, in ? "tail_in" : "tail_out", at, .5f, 1); }
			if (d > 26 && d < 260) LATER.add(new Later(p, o, o.getEyePosition().add(at.subtract(o.getEyePosition()).scale(Math.min(1, 22 / d))), id.replace("shot_", "far_"), (float) Math.min(1, (d - 26) / 22) * (float) (1 - d / 290), pitch, now + (int) (d / 17)));
		}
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
		st.reloadStart = p.level().getServer().getTickCount(); st.heard = 0;
	}

	/** Sin cargador: se meten los cartuchos uno a uno. */
	public static boolean byHand(GunStats g) { return java.util.Set.of("kar98k", "mosin", "win94", "s1897", "s686", "dbs", "r1895", "r45").contains(g.id()); }
	/** Los pasos de la recarga suenan cuando toca: sale el cargador, entra otro y se monta el arma. */
	private static void steps(ServerPlayer p, State st, GunStats g, int now) {
		float k = (now - st.reloadStart) / (float) Math.max(1, st.reloadEnd - st.reloadStart);
		float[] at = byHand(g) ? new float[] {.2f, .35f, .5f, .65f, .82f} : new float[] {.1f, .58f, .8f};
		if (st.heard >= at.length || k < at[st.heard]) return;
		boolean end = st.heard == at.length - 1;
		sound(p.level(), p, Sounds.get(end ? g.cls().equals("sg") ? "pump" : g.cls().equals("sr") ? "bolt" : "rack" : byHand(g) ? "shell" : st.heard == 0 ? "mag_out" : "mag_in"), .7f, 1);
		st.heard++;
	}

	static void tick(MinecraftServer server) {
		int time = server.getTickCount();
		for (Later l : List.copyOf(LATER)) if (time >= l.when) { LATER.remove(l); if (l.from.hasDisconnected()) continue; if (l.to == null) sound(l.from.level(), l.from, Sounds.get(l.id), l.volume, l.pitch); else if (!l.to.hasDisconnected()) play(l.to, l.id, l.at, l.volume, l.pitch); }
		BULLETS.removeIf(b -> b.owner.isRemoved() || --b.life < 0 || !step(b));
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			State st = state(p);
			if (st.reloadEnd < 0) continue;
			ItemStack stack = p.getMainHandItem();
			if (stack != st.reloading || !p.isAlive()) { st.reloadEnd = -1; continue; }
			if (stack.getItem() instanceof GunItem q) steps(p, st, q.stats, time);
			if (time < st.reloadEnd) continue;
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
		}
	}

	private static final java.util.Set<net.minecraft.world.level.block.SoundType> METAL = java.util.Set.of(net.minecraft.world.level.block.SoundType.METAL, net.minecraft.world.level.block.SoundType.IRON, net.minecraft.world.level.block.SoundType.COPPER, net.minecraft.world.level.block.SoundType.CHAIN, net.minecraft.world.level.block.SoundType.ANVIL);

	/** De qué está hecho lo que recibe la bala, para el sonido, las esquirlas y el agujero. */
	private static int material(net.minecraft.world.level.block.state.BlockState s) {
		var t = s.getSoundType(); if (METAL.contains(t)) return 1;
		if (t == net.minecraft.world.level.block.SoundType.GLASS) return 3;
		if (t == net.minecraft.world.level.block.SoundType.WOOD || s.is(net.minecraft.tags.BlockTags.PLANKS) || s.is(net.minecraft.tags.BlockTags.LOGS)) return 2;
		if (t == net.minecraft.world.level.block.SoundType.SAND || t == net.minecraft.world.level.block.SoundType.GRAVEL || t == net.minecraft.world.level.block.SoundType.GRASS || t == net.minecraft.world.level.block.SoundType.SNOW || t == net.minecraft.world.level.block.SoundType.WOOL) return 4;
		return 0;
	}

	/** Golpe con lo que lleve en la casilla de cuerpo a cuerpo. */
	static void melee(ServerPlayer p) {
		ItemStack s = p.getInventory().getItem(5);
		if (!(s.getItem() instanceof MeleeItem m) || !p.isAlive() || p.isSpectator() || Vehicle.busy(p) || p.getCooldowns().isOnCooldown(s) || com.armas.game.Game.active() && !com.armas.game.Game.current().canFight(p)) return;
		p.getCooldowns().addCooldown(s, m.cooldown);
		Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(3));
		sound(p.level(), p, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, .7f, 1.2f);
		var wall = p.level().clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = wall.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(p, eye, end, new AABB(eye, end).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator(), 9);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity target)) return;
		boolean behind = target.getLookAngle().multiply(1, 0, 1).normalize().dot(p.getLookAngle().multiply(1, 0, 1).normalize()) > .5;
		float amount = m.damage * (behind && target instanceof ServerPlayer ? 2 : 1); // por la espalda, el doble
		weapon = m.id; lastHead = false;
		boolean hurt;
		try { hurt = target.hurtServer(p.level(), p.level().damageSources().playerAttack(p), target instanceof ServerPlayer ? amount : amount * bonus); } finally { weapon = ""; }
		if (!hurt) return;
		if (m.id.equals("sarten")) sound(p.level(), p, net.minecraft.sounds.SoundEvents.ANVIL_LAND, .5f, 1.8f);
		Stats.add(p, Stats.DAMAGE, Math.round(amount * 5));
		if (ServerPlayNetworking.canSend(p, Net.Hit.TYPE)) ServerPlayNetworking.send(p, new Net.Hit(target.isAlive() ? 0 : 2));
	}

	/** La sartén guardada a la espalda para las balas que llegan por detrás. */
	private static boolean pan(Bullet b, LivingEntity target, double rel) {
		if (!(target instanceof ServerPlayer p) || rel < .4 || rel > .82 || p.getInventory().getSelectedSlot() == 5 || !(p.getInventory().getItem(5).getItem() instanceof MeleeItem m) || !m.id.equals("sarten")) return false;
		if (p.getLookAngle().multiply(1, 0, 1).normalize().dot(b.vel.multiply(1, 0, 1).normalize()) < .6) return false;
		b.level.playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1, 2);
		return true;
	}

	/** Avanza un tick. Devuelve false cuando la bala ha terminado. */
	private static boolean step(Bullet b) {
		Vec3 to = b.pos.add(b.vel);
		var block = b.level.clip(new ClipContext(b.pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b.owner));
		Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(b.owner, b.pos, end, new AABB(b.pos, end).inflate(1),
			e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator(), b.pos.distanceToSqr(end));
		LivingEntity target = null; Vec3 at = end; double near = b.pos.distanceTo(end);
		if (hit != null && hit.getEntity() instanceof LivingEntity l) {
			// Punto exacto sobre la caja, no la posición de la entidad.
			target = l; at = l.getBoundingBox().inflate(.05).clip(b.pos, end).orElse(hit.getLocation()); near = b.pos.distanceTo(at);
		}
		// Quien se inclina asoma la cabeza fuera de su caja, y una presa disfrazada ocupa el bloque entero
		for (ServerPlayer o : b.level.players()) {
			if (o == b.owner || !o.isAlive() || o.isSpectator()) continue;
			AABB body = com.armas.game.Game.active() ? com.armas.game.Game.current().body(o) : null; Vec3 lean = body == null ? Stance.shift(o, Stance.lean(o)) : Vec3.ZERO;
			if (body == null && lean == Vec3.ZERO) continue;
			Vec3 c = o.getEyePosition().add(lean); AABB box = body != null ? body : new AABB(c.x - .25, c.y - .6, c.z - .25, c.x + .25, c.y + .25, c.z + .25);
			Vec3 p = box.contains(b.pos) ? b.pos : box.clip(b.pos, end).orElse(null);
			if (p == null || p.distanceTo(b.pos) > near) continue;
			target = o; near = p.distanceTo(b.pos); at = body != null ? o.position().add(0, .55, 0) : p.subtract(0, lean.y, 0);
		}
		// La chapa para lo que haya detrás, pero no protege a quien va dentro
		Vehicle car = null;
		for (Vehicle v : b.level.getEntitiesOfClass(Vehicle.class, new AABB(b.pos, end).inflate(1))) {
			if (v.plane() || v == b.owner.getVehicle() || target != null && target.getVehicle() == v) continue;
			Vec3 p = v.getBoundingBox().contains(b.pos) ? b.pos : v.getBoundingBox().clip(b.pos, end).orElse(null);
			if (p != null && p.distanceTo(b.pos) < near) { car = v; near = p.distanceTo(b.pos); at = p; }
		}
		if (car != null) {
			car.damage(b.gun.damage() / 5f, b.owner);
			b.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 5, .05, .05, .05, .25); b.level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 1, 1.2f);
			if (ServerPlayNetworking.canSend(b.owner, Net.Hit.TYPE)) ServerPlayNetworking.send(b.owner, new Net.Hit(0));
			return false;
		}
		if (target != null) { damage(b, target, at, b.travelled + near); return false; }
		if (block.getType() != HitResult.Type.MISS) {
			var scene = com.armas.game.Game.active() ? com.armas.game.Game.current().scene() : null;
			if (scene != null && scene.hit(block.getBlockPos(), b.owner)) { b.travelled += end.distanceTo(b.pos); b.pos = end; return true; }
			if (com.armas.game.Game.active()) com.armas.game.Game.current().missed(b.owner, block.getBlockPos());
			var state = b.level.getBlockState(block.getBlockPos()); int mat = material(state);
			var mark = new Net.Impact((float) end.x, (float) end.y, (float) end.z, block.getDirection().get3DDataValue(), mat);
			for (ServerPlayer o : b.level.players()) if (o.distanceToSqr(end) < 70 * 70 && ServerPlayNetworking.canSend(o, Net.Impact.TYPE)) ServerPlayNetworking.send(o, mark);
			if (mat == 1) b.level.playSound(null, end.x, end.y, end.z, net.minecraft.sounds.SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, .8f, 1.4f + b.level.getRandom().nextFloat() * .3f);
			else if (mat == 3) b.level.playSound(null, end.x, end.y, end.z, net.minecraft.sounds.SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, .45f, 1.5f);
			else b.level.playSound(null, end.x, end.y, end.z, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, .45f, 1.25f + b.level.getRandom().nextFloat() * .2f);
			return false;
		}
		b.travelled += b.vel.length();
		b.pos = to;
		b.vel = b.vel.add(0, -GRAVITY, 0);
		return b.pos.y > b.level.getMinY() - 16;
	}

	private static void damage(Bullet b, LivingEntity target, Vec3 at, double distance) {
		double rel = (at.y - target.getY()) / target.getBbHeight();
		if (pan(b, target, rel)) return;
		boolean head = at.y >= target.getEyeY() - .22;
		float zone = head ? b.gun.head() : rel < .42 ? .65f : 1;
		double range = b.gun.range() * b.rangeFactor;
		double falloff = distance <= range ? 1 : Math.max(b.gun.pellets() > 1 ? .1 : .5, 1 - (distance - range) / (range * 2));
		float amount = (float) (b.gun.damage() / 5 * zone * falloff * (1 + .75 * b.power) * (target instanceof ServerPlayer ? 1 : bonus));
		lastHead = head;
		weapon = b.gun.id();
		boolean hurt;
		try { hurt = target.hurtServer(b.level, b.level.damageSources().source(BULLET, b.owner), amount); } finally { weapon = ""; }
		if (hurt) { Stats.add(b.owner, Stats.HITS, 1); if (head) Stats.add(b.owner, Stats.HEADS, 1); Stats.add(b.owner, Stats.DAMAGE, Math.round(Math.min(amount, 60) * 5)); }
		b.level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 2, .1, .1, .1, .1);
		if (hurt && ServerPlayNetworking.canSend(b.owner, Net.Hit.TYPE)) ServerPlayNetworking.send(b.owner, new Net.Hit(!target.isAlive() ? 2 : head ? 1 : 0));
	}
}
