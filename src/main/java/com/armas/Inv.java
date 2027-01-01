package com.armas;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Reparto fijo del inventario: 1 y 2 armas principales, 3 pistola, 4 vendas, 5 botiquines, 6 cuerpo a cuerpo, 7 a 9 granadas; el resto, a la mochila. */
public final class Inv {
	private static final int[] MAIN = {0, 1}, SIDE = {2}, BANDAGE = {3}, KIT = {4}, MELEE = {5}, THROW = {6, 7, 8}, NONE = {};

	/** Casillas propias de un objeto; vacío si va a la mochila. */
	public static int[] home(ItemStack s) {
		if (s.getItem() instanceof GunItem g) return g.stats.cls().equals("pistol") ? SIDE : MAIN;
		if (s.getItem() instanceof HealItem) return s.is(Armas.ITEMS.get("venda")) ? BANDAGE : KIT;
		if (s.getItem() instanceof MeleeItem) return MELEE;
		if (s.getItem() instanceof ThrowItem) return THROW;
		return NONE;
	}
	private static boolean isHome(ItemStack s, int slot) { for (int h : home(s)) if (h == slot) return true; return false; }
	private static int free(Player p, ItemStack s) { for (int h : home(s)) if (p.getInventory().getItem(h).isEmpty()) return h; return -1; }
	public static boolean owns(Player p, ItemStack s) { for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(s.getItem())) return true; return false; }
	private static ItemStack worn(Player p, ItemStack s) { return p.getItemBySlot(p.getEquipmentSlotForItem(s)); }

	private static boolean single(ItemStack s) { return s.getItem() instanceof GunItem || s.getItem() instanceof MeleeItem; }
	/** Si se recoge solo al pasar por encima. Lo usan el servidor y los avisos del cliente. */
	public static boolean fits(Player p, ItemStack s) {
		if (s.has(Armas.LIVE)) return false;
		if (single(s)) return !owns(p, s) && free(p, s) >= 0;
		int level = Armas.armorLevel(s);
		if (level > 0) { ItemStack w = worn(p, s); return w.isEmpty() || Armas.armorLevel(w) > 0 && Armas.armorLevel(w) < level; }
		return true;
	}
	private static boolean may(ServerPlayer p, ItemStack s) { return !com.armas.game.Game.active() || com.armas.game.Game.current().mayTake(p, s); }
	/** Lo que alguien tira no vuelve a sus manos por pisarlo. */
	public static boolean auto(ServerPlayer p, ItemEntity e) { return !p.isSpectator() && e.getOwner() != p && may(p, e.getItem()) && fits(p, e.getItem()); }

	public static void select(ServerPlayer p, int slot) {
		p.getInventory().setSelectedSlot(slot);
		p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(slot));
	}

	public static void drop(ServerPlayer p, ItemStack s) {
		if (s.isEmpty()) return;
		ItemEntity e = new ItemEntity(p.level(), p.getX(), p.getY() + .6, p.getZ(), s.copy());
		e.setThrower(p); e.setPickUpDelay(10);
		p.level().addFreshEntity(e);
	}

	/** Da un arma en su casilla. Con las principales ocupadas, sustituye a la que lleva en la mano y devuelve la vieja. */
	public static ItemStack give(ServerPlayer p, ItemStack gun) {
		int slot = free(p, gun), held = p.getInventory().getSelectedSlot();
		if (slot < 0) slot = isHome(gun, held) ? held : home(gun)[0];
		ItemStack old = p.getInventory().getItem(slot);
		p.getInventory().setItem(slot, gun);
		select(p, slot);
		return old;
	}

	/** Coger a mano: cambia el arma o la protección que llevas por la del suelo. */
	public static void take(ServerPlayer p, int id) {
		if (!p.isAlive() || p.isSpectator() || !(p.level().getEntity(id) instanceof ItemEntity e) || !e.isAlive() || e.distanceTo(p) > 4.5) return;
		ItemStack s = e.getItem();
		if (s.has(Armas.LIVE) || !may(p, s)) return;
		if (single(s)) { ItemStack got = s.copy(); e.discard(); drop(p, give(p, got)); }
		else if (Armas.armorLevel(s) > 0) {
			if (Armas.armorLevel(worn(p, s)) == 0 && !worn(p, s).isEmpty()) return; // planeando
			ItemStack got = s.copy(); e.discard(); wear(p, got);
		} else { int n = s.getCount(); if (!p.getInventory().add(s)) { if (s.getCount() == n) return; } if (s.isEmpty()) e.discard(); else e.setItem(s.copy()); }
		p.level().playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sounds.SoundEvents.ITEM_PICKUP, net.minecraft.sounds.SoundSource.PLAYERS, .4f, 1.4f);
	}
	private static void wear(ServerPlayer p, ItemStack s) {
		EquipmentSlot slot = p.getEquipmentSlotForItem(s);
		ItemStack old = p.getItemBySlot(slot).copy();
		p.setItemSlot(slot, s);
		drop(p, old);
	}

	/** Deja cada cosa en su zona. Se llama en cada tick; si alguien está moviendo algo, espera. */
	public static void tidy(ServerPlayer p) {
		if (!p.inventoryMenu.getCarried().isEmpty()) return;
		var inv = p.getInventory();
		for (int i = 0; i < 36; i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty() || isHome(s, i)) continue;
			if (Armas.armorLevel(s) > 0) { inv.setItem(i, ItemStack.EMPTY); if (fits(p, s)) wear(p, s); else drop(p, s); continue; }
			boolean same = false; // las granadas se juntan con las iguales antes de ocupar otra casilla
			if (!single(s)) for (int h : home(s)) { merge(s, inv.getItem(h)); same |= inv.getItem(h).is(s.getItem()); }
			if (s.isEmpty()) continue;
			int to = same ? -1 : free(p, s);
			if (to >= 0) { inv.setItem(i, ItemStack.EMPTY); inv.setItem(to, s); if (i == inv.getSelectedSlot()) select(p, to); continue; }
			if (single(s)) { inv.setItem(i, ItemStack.EMPTY); drop(p, s); continue; }
			if (i < 9) {
				for (int j = 9; j < 36 && !s.isEmpty(); j++) merge(s, inv.getItem(j));
				for (int j = 9; j < 36 && !s.isEmpty(); j++) if (inv.getItem(j).isEmpty()) { inv.setItem(i, ItemStack.EMPTY); inv.setItem(j, s); break; }
			}
		}
	}
	private static void merge(ItemStack from, ItemStack to) {
		if (from.isEmpty() || !ItemStack.isSameItemSameComponents(from, to)) return;
		int n = Math.min(from.getCount(), to.getMaxStackSize() - to.getCount());
		if (n > 0) { to.grow(n); from.shrink(n); }
	}
	public static String id(ItemStack s) { return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(); }
}
