package com.armas;

import com.armas.game.Game;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** Coche, moto y barca, y el avión del battle royale. Los conduce el cliente de quien va al volante, como las barcas de Minecraft. */
public final class Vehicle extends Entity {
	/** accel en bloques por tick al cuadrado; turn en grados por tick. seats: lado, alto y delante de cada asiento. */
	public record Kind(String id, String name, float w, float h, float hp, double max, double accel, float turn, float step, double[]... seats) {}
	public static final Map<String, Kind> KINDS = new LinkedHashMap<>();
	private static final Map<String, EntityType<Vehicle>> TYPES = new LinkedHashMap<>();
	private static final EntityDataAccessor<Float> HP = SynchedEntityData.defineId(Vehicle.class, EntityDataSerializers.FLOAT);

	// Mandos del jugador de este cliente
	public static volatile float gas, wheel;
	public static volatile boolean brake;

	/** Mandos cuando conduce un bot. */
	public float botGas, botWheel; public boolean botBrake;

	public final Kind kind;
	private double speed;
	private Vec3 last;
	private float lastYaw;
	private double moved;
	private ServerPlayer lastHit;
	/** Inclinación en las curvas, solo para el dibujo. */
	public float tilt, oTilt;

	private Vehicle(EntityType<?> type, Level level, Kind kind) { super(type, level); this.kind = kind; }

	static void register() {
		kind(new Kind("coche", "Coche", 2.3f, 1.5f, 110, .85, .022, 3.4f, 1.1f, new double[] {.42, .8, 0}, new double[] {-.42, .8, 0}, new double[] {.42, .8, -1.05}, new double[] {-.42, .8, -1.05}));
		kind(new Kind("moto", "Moto", 1, 1.1f, 60, 1, .03, 4.4f, 1.1f, new double[] {0, .82, -.1}, new double[] {0, .86, -.7}));
		kind(new Kind("barca", "Barca", 2.2f, .9f, 90, .8, .02, 3, .4f, new double[] {.42, .7, .05}, new double[] {-.42, .7, .05}, new double[] {.42, .7, -1.2}, new double[] {-.42, .7, -1.2}));
		kind(new Kind("avion", "Avión", 4, 4, 1, 0, 0, 0, 0, new double[] {0, 0, 0}));
	}
	private static void kind(Kind k) {
		KINDS.put(k.id, k);
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Armas.id(k.id));
		TYPES.put(k.id, Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Vehicle>of((t, l) -> new Vehicle(t, l, k), MobCategory.MISC).sized(k.w, k.h).fireImmune().clientTrackingRange(k.id.equals("avion") ? 20 : 10).updateInterval(1).build(key)));
	}
	public static EntityType<Vehicle> type(String id) { return TYPES.get(id); }
	public static Vehicle spawn(ServerLevel level, String id, double x, double y, double z, float yaw) {
		Vehicle v = new Vehicle(TYPES.get(id), level, KINDS.get(id));
		v.snapTo(x, y, z, yaw, 0); v.lastYaw = yaw;
		level.addFreshEntity(v);
		return v;
	}

	public boolean plane() { return kind.id.equals("avion"); }
	private boolean boat() { return kind.id.equals("barca"); }
	public float health() { return Math.max(0, entityData.get(HP) / kind.hp); }
	/** Bloques por tick, medidos: valen en cualquier lado. */
	public double pace() { return moved; }
	/** Quien conduce o va en el avión no puede usar armas. */
	public static boolean busy(Entity p) { return p.getVehicle() instanceof Vehicle v && (v.plane() || v.getControllingPassenger() == p); }

	/** Tecla de subir y bajar. */
	static void ride(ServerPlayer p, int id) {
		if (p.isPassenger()) { p.stopRiding(); return; }
		if (!p.isAlive() || p.isSpectator() || Game.active() && !Game.current().canFight(p)) return;
		if (p.level().getEntity(id) instanceof Vehicle v && !v.plane() && v.getBoundingBox().inflate(3).intersects(p.getBoundingBox())) { Stance.set(p, false); p.startRiding(v); }
	}

	// ---- entidad ----
	@Override protected void defineSynchedData(SynchedEntityData.Builder b) { b.define(HP, 100f); }
	@Override protected void readAdditionalSaveData(ValueInput in) {}
	@Override protected void addAdditionalSaveData(ValueOutput out) {}
	@Override public boolean shouldBeSaved() { return false; } // el modo los vuelve a poner
	@Override public boolean hurtServer(ServerLevel l, DamageSource src, float amount) { return false; }
	@Override public boolean canBeCollidedWith(Entity other) { return !plane(); }
	@Override public boolean canCollideWith(Entity e) { return e.canBeCollidedWith(this) && !isPassengerOfSameVehicle(e); }
	@Override public float maxUpStep() { return kind.step; }
	@Override protected InterpolationHandler createInterpolationHandler() { return LinearInterpolationHandler.create(this, 3); }
	@Override protected boolean canAddPassenger(Entity p) { return plane() || getPassengers().size() < kind.seats.length; }
	@Override public LivingEntity getControllingPassenger() { return !plane() && getFirstPassenger() instanceof LivingEntity l ? l : null; }
	@Override protected Vec3 getPassengerAttachmentPoint(Entity p, EntityDimensions d, float scale) {
		double[] s = kind.seats[Math.clamp(getPassengers().indexOf(p), 0, kind.seats.length - 1)];
		return new Vec3(s[0], s[1], s[2]).yRot(-getYRot() * (float) (Math.PI / 180));
	}
	@Override public Vec3 getDismountLocationForPassenger(LivingEntity p) {
		double r = kind.w / 2 + .5;
		for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, -1}, {0, 1}, {1, -1}, {-1, -1}}) for (double up : new double[] {0, 1, -1}) {
			Vec3 at = position().add(new Vec3(d[0] * r, up + .05, d[1] * (r + .7)).yRot(-getYRot() * (float) (Math.PI / 180)));
			if (level().noCollision(p, p.getBoundingBox().move(at.subtract(p.position())))) return at;
		}
		return new Vec3(getX(), getBoundingBox().maxY, getZ());
	}

	@Override public void tick() {
		if (last == null) { last = position(); if (!level().isClientSide()) entityData.set(HP, kind.hp); }
		super.tick();
		if (!plane() && (isLocalInstanceAuthoritative() || robot())) drive();
		moved = position().subtract(last).horizontalDistance(); last = position();
		float turned = net.minecraft.util.Mth.wrapDegrees(getYRot() - lastYaw); lastYaw = getYRot();
		oTilt = tilt; tilt += (Math.clamp(turned * 5, -24, 24) * (float) Math.min(1, moved * 2) - tilt) * .3f;
		if (level().isClientSide()) {
			if (!plane()) for (Entity p : getPassengers()) if (p.isLocalInstanceAuthoritative()) { p.setYRot(p.getYRot() + turned); p.setYHeadRot(p.getYRot()); }
		} else if (!plane()) serverTick((ServerLevel) level());
	}

	/** Altura del agua a la que flota, o -999 si aquí no hay. */
	private double surface() {
		for (int i = 1; i >= -1; i--) { BlockPos p = BlockPos.containing(getX(), getY() + i, getZ()); var f = level().getFluidState(p); if (f.is(FluidTags.WATER)) return p.getY() + f.getHeight(level(), p); }
		return -999;
	}

	private boolean robot() { return !level().isClientSide() && Bots.is(getControllingPassenger()); }
	private void drive() {
		boolean bot = robot(), mine = level().isClientSide() || bot; // en el servidor, sin conductor solo rueda hasta pararse
		boolean brake = bot ? botBrake : Vehicle.brake;
		float g = !mine ? 0 : bot ? botGas : gas, w = !mine ? 0 : bot ? botWheel : wheel;
		double water = surface(); boolean wet = water > -900 && water > getY() + .1, grip = boat() ? wet : onGround();
		if (grip) speed += g * kind.accel * (g < 0 && speed > 0 ? 2.2 : 1);
		speed *= mine && brake ? .88 : g == 0 ? .965 : .99;
		if (boat() ? !wet : wet) speed *= .8;
		speed = Math.clamp(speed, -kind.max * .35, kind.max);
		if (Math.abs(speed) < .004) speed = 0;
		setYRot(getYRot() + w * kind.turn * (float) Math.clamp(speed / .28, -1, 1) * (mine && brake ? 1.35f : 1));
		double fall = getDeltaMovement().y;
		if (boat() && wet) fall = Math.clamp((water - .32 - getY()) * .25, -.15, .15); else fall = Math.max(-1.6, wet ? Math.max(fall - .02, -.12) : fall - .06);
		Vec3 dir = Vec3.directionFromRotation(0, getYRot());
		setDeltaMovement(dir.x * speed, fall, dir.z * speed);
		Vec3 from = position();
		move(MoverType.SELF, getDeltaMovement());
		double real = position().subtract(from).horizontalDistance();
		if (horizontalCollision && real < Math.abs(speed) * .8) speed = Math.signum(speed) * real * .6; // choque
		if (onGround()) setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
	}

	// ---- daño ----
	/** Lo que quita una bala o una explosión, en la misma escala que a un jugador. */
	public void damage(float amount, ServerPlayer by) {
		if (com.armas.game.Game.active()) amount *= com.armas.game.Game.current().wreck(this);
		if (plane() || isRemoved() || level().isClientSide()) return;
		if (by != null) lastHit = by;
		entityData.set(HP, entityData.get(HP) - amount);
	}

	private void serverTick(ServerLevel l) {
		if (getY() < 40) { discard(); return; }
		boolean drowned = !boat() && surface() > getY() + 1;
		if (drowned && tickCount % 5 == 0) damage(2, null);
		float hp = health();
		if (hp <= 0) {
			Vec3 at = position().add(0, .9, 0);
			List<Entity> inside = List.copyOf(getPassengers());
			ejectPassengers(); discard();
			for (Entity e : inside) if (e instanceof LivingEntity v) Grenades.harm(l, v, lastHit, 16, kind.id);
			Grenades.blast(l, at, 5.5, 24, lastHit, kind.id);
			return;
		}
		if (hp < .45 && tickCount % (hp < .2 ? 2 : 5) == 0) l.sendParticles(hp < .2 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE, true, true, getX(), getY() + 1, getZ(), 2, .3, .1, .3, .02);
		if (moved > .28 && getControllingPassenger() instanceof ServerPlayer driver) for (LivingEntity e : l.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(.25, 0, .25), e -> e.isAlive() && !e.isSpectator() && e.getVehicle() != this)) {
			if (!Grenades.harm(l, e, driver, (float) (moved * 24), kind.id)) continue;
			Vec3 d = e.position().subtract(position()).multiply(1, 0, 1).normalize();
			e.push(d.x * moved, .3, d.z * moved); if (e instanceof ServerPlayer q) q.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(q));
			l.playSound(null, getX(), getY(), getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.2f, .7f);
		}
	}
}
