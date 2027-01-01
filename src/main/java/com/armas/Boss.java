package com.armas;

import java.util.function.BiFunction;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.Level;

/** Los jefes de zombies: cada uno con su cuerpo y su manera de pelear. Lo que hacen está en game/Bosses. */
public final class Boss extends Zombie {
	/** life y damage multiplican lo que toca por ronda. */
	public enum Kind {
		CARNICERO("El Carnicero", .95f, 2.3f, .21, 1.1, 1.4), VIUDA("La Viuda", 1.2f, 1.7f, .3, .8, 1), CAMPANERO("El Campanero", .85f, 2.6f, .19, .9, 1.1), PORTERO("El Portero", 1, 2.4f, .21, .6, 1.3),
		BUZO("El Buzo", .9f, 2.3f, .18, .9, 1), SIAMESES("Los Siameses", 1.05f, 2.1f, .24, .7, 1.1), TOPO("El Topo", 1, 1.6f, .26, .9, 1.2), TITIRITERO("El Titiritero", .7f, 2.7f, .18, .5, .8),
		LOCOMOTORA("La Locomotora", 1.25f, 2.7f, .2, .75, 1.6), COLMENAR("El Colmenar", 1.2f, 2.8f, .16, .6, 1.2), RELOJERO("El Relojero", 1, 2.9f, .17, 1, 1.3), REINA("La Reina Raíz", 1.1f, 3, .17, 1, 1.3),
		TITAN("Titán", 1.25f, 3.9f, .25, 1, 1), MITAD("Siamés", .6f, 2, .3, 1, .7), NIDO("Nido", .9f, 1, 0, 1, 0);
		public final String title; public final float w, h; public final double speed, life, damage;
		Kind(String title, float w, float h, double speed, double life, double damage) { this.title = title; this.w = w; this.h = h; this.speed = speed; this.life = life; this.damage = damage; }
	}
	/** Lo que está haciendo, para el dibujo. */
	public static final int CALM = 0, WARN = 1, STRIKE = 2, STUN = 3, BURIED = 4;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Boss.class, EntityDataSerializers.INT), ACT = SynchedEntityData.defineId(Boss.class, EntityDataSerializers.INT);
	public static EntityType<Boss> TYPE;

	/** Cuánto le hace cada golpe; cero o menos, rebota. */
	public BiFunction<DamageSource, Float, Float> guard;
	private int actAt;

	public Boss(EntityType<? extends Boss> type, Level level) { super(type, level); }

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Armas.id("jefe"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Boss>of(Boss::new, MobCategory.MONSTER).sized(1, 2.3f).clientTrackingRange(8).build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Zombie.createAttributes());
	}
	public static Boss of(ServerLevel l, Kind k) {
		Boss b = new Boss(TYPE, l); b.entityData.set(KIND, k.ordinal()); b.refreshDimensions();
		b.setCustomName(Component.literal(k.title)); b.setPersistenceRequired(); b.setSilent(true);
		return b;
	}

	public Kind kind() { return Kind.values()[Math.clamp(entityData.get(KIND), 0, Kind.values().length - 1)]; }
	public int act() { return entityData.get(ACT); }
	public void act(int a) { entityData.set(ACT, a); }
	/** Ticks desde que empezó lo que está haciendo. */
	public int since() { return tickCount - actAt; }

	@Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(KIND, 0); b.define(ACT, 0); }
	@Override public void onSyncedDataUpdated(EntityDataAccessor<?> a) { super.onSyncedDataUpdated(a); if (KIND.equals(a)) refreshDimensions(); if (ACT.equals(a)) actAt = tickCount; }
	@Override public EntityDimensions getDefaultDimensions(Pose pose) { if (entityData == null) return super.getDefaultDimensions(pose); Kind k = kind(); return EntityDimensions.scalable(k.w, k.h).withEyeHeight(k.h * .87f); }
	@Override public boolean shouldBeSaved() { return false; }
	@Override protected boolean isSunSensitive() { return false; }
	@Override protected boolean convertsInWater() { return false; }
	@Override public boolean hurtServer(ServerLevel l, DamageSource src, float amount) {
		if (guard != null) amount = guard.apply(src, amount);
		if (amount <= 0) { if (tickCount % 2 == 0) l.playSound(null, getX(), getEyeY(), getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, .7f, .8f); return false; }
		return super.hurtServer(l, src, amount);
	}
}
