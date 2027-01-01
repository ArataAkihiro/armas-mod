package com.armas;

import com.armas.game.Game;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class Armas implements ModInitializer {
	private static final java.util.List<net.minecraft.world.item.Item> ARMOR = java.util.List.of(net.minecraft.world.item.Items.LEATHER_HELMET, net.minecraft.world.item.Items.LEATHER_CHESTPLATE, net.minecraft.world.item.Items.IRON_HELMET, net.minecraft.world.item.Items.IRON_CHESTPLATE, net.minecraft.world.item.Items.DIAMOND_HELMET, net.minecraft.world.item.Items.DIAMOND_CHESTPLATE);
	/** Nivel de casco o chaleco, de 1 a 3; 0 si no lo es. */
	public static int armorLevel(net.minecraft.world.item.ItemStack s) { int i = s.isEmpty() ? -1 : ARMOR.indexOf(s.getItem()); return i < 0 ? 0 : i / 2 + 1; }

	public static final String ID = "armas";
	public static final Map<String, Item> ITEMS = new LinkedHashMap<>();
	public static final List<GunItem> GUNS = new ArrayList<>();
	public static final DataComponentType<Integer> AMMO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("ammo"),
		DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation().build());

	/** Nivel de mejora del arma en el modo zombies. */
	public static final DataComponentType<Integer> POWER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("power"),
		DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).ignoreSwapAnimation().build());

	/** Objeto que forma parte del juego y no se puede coger: granada en el aire o potenciador. */
	public static final DataComponentType<Boolean> LIVE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("live"),
		DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());

	public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(ID, path); }

	/** Barril explosivo. */
	public static net.minecraft.world.level.block.Block DRUM;
	private static <T extends Item> T item(String name, Function<Item.Properties, T> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		T item = Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
		ITEMS.put(name, item);
		return item;
	}

	public static ItemStack loaded(GunItem gun) {
		ItemStack s = new ItemStack(gun);
		s.set(AMMO, gun.stats.mag());
		return s;
	}

	@Override
	public void onInitialize() {
		for (GunStats g : GunStats.load()) GUNS.add(item(g.id(), p -> new GunItem(g, p.stacksTo(1).component(AMMO, 0))));
		String[][] att = {{"S", "reddot", "holo", "x2", "x4", "x8"}, {"M", "silencer", "compensator", "flashhider"}, {"G", "vertical", "angled"}, {"C", "extmag", "quickmag"}, {"K", "tacstock"}};
		for (String[] group : att) for (int i = 1; i < group.length; i++) { String a = group[i]; item(a, p -> new AttachmentItem(a, group[0].charAt(0), p)); }
		for (String a : new String[] {"762", "556", "9", "45", "12", "300"}) item("ammo_" + a, p -> new Item(p.stacksTo(99)));
		item("venda", p -> new HealItem(50, 5, p.stacksTo(10)));
		item("botiquin", p -> new HealItem(120, 20, p.stacksTo(2)));
		for (String a : new String[] {"granada", "humo", "aturdidora", "molotov"}) item(a, p -> new ThrowItem(a, p.stacksTo(3)));
		item("cuchillo", p -> new MeleeItem("cuchillo", 8, 10, p.stacksTo(1)));
		item("sarten", p -> new MeleeItem("sarten", 13, 18, p.stacksTo(1)));
		for (String a : new String[] {"coche", "moto", "barca", "avion"}) item(a, p -> new Item(p.stacksTo(1))); // dan el modelo y el icono de las bajas
		DRUM = Registry.register(BuiltInRegistries.BLOCK, id("barril"), new net.minecraft.world.level.block.Block(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id("barril"))).strength(-1, 3600000).noOcclusion().sound(net.minecraft.world.level.block.SoundType.METAL)));
		Sounds.register();
		Vehicle.register();
		Boss.register();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("main"), FabricCreativeModeTab.builder().title(Component.translatable("itemGroup.armas.main"))
			.icon(() -> new ItemStack(ITEMS.get("akm"))).displayItems((params, out) -> ITEMS.values().forEach(i -> out.accept(i instanceof GunItem g ? loaded(g) : new ItemStack(i)))).build());

		Net.register();
		ServerPlayNetworking.registerGlobalReceiver(Net.Fire.TYPE, (msg, ctx) -> Combat.fire(ctx.player(), msg));
		ServerPlayNetworking.registerGlobalReceiver(Net.Reload.TYPE, (msg, ctx) -> Combat.reload(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(Net.Attach.TYPE, (msg, ctx) -> GunItem.equip(ctx.player(), msg));
		ServerPlayNetworking.registerGlobalReceiver(Net.Loadout.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().choose(ctx.player(), msg); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Mode.TYPE, (msg, ctx) -> Game.request(ctx.player(), msg.id()));
		ServerPlayNetworking.registerGlobalReceiver(Net.Take.TYPE, (msg, ctx) -> { if (Game.active()) Inv.take(ctx.player(), msg.id()); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Ping.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().ping(ctx.player(), msg); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Hand.TYPE, (msg, ctx) -> { if (msg.grenade()) Grenades.quick(ctx.player()); else Combat.melee(ctx.player()); });
		ServerTickEvents.END_SERVER_TICK.register(Combat::tick);
		ServerTickEvents.END_SERVER_TICK.register(Stance::tick);
		ServerPlayNetworking.registerGlobalReceiver(Net.Lean.TYPE, (msg, ctx) -> Stance.lean(ctx.player(), msg.dir()));
		ServerPlayNetworking.registerGlobalReceiver(Net.Ride.TYPE, (msg, ctx) -> Vehicle.ride(ctx.player(), msg.id()));
		ServerPlayNetworking.registerGlobalReceiver(Net.Prop.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().prop(ctx.player(), msg.action()); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Down.TYPE, (msg, ctx) -> Stance.set(ctx.player(), msg.on()));
		ServerPlayNetworking.registerGlobalReceiver(Net.Vote.TYPE, (msg, ctx) -> com.armas.game.Game.vote(ctx.player(), msg.choice()));
		ServerTickEvents.END_SERVER_TICK.register(Grenades::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> { Combat.clear(); Grenades.clear(); Stats.clear(); Stance.clear(); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Lamp.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().lamp(ctx.player(), msg.on()); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Act.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().act(ctx.player(), msg.on()); });
		ServerPlayNetworking.registerGlobalReceiver(Net.Point.TYPE, (msg, ctx) -> { if (Game.active()) Game.current().point(ctx.player()); });
		Game.register();
		ServerTickEvents.END_SERVER_TICK.register(Bots::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> Bots.clear());
	}
}
