package com.armas.client;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.Net;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Estado local: apuntado, retroceso y ritmo de disparo. */
public final class GunClient {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Armas.id("main"));
	static final KeyMapping RELOAD = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.reload", InputConstants.KEY_R, CATEGORY));
	static final KeyMapping EQUIP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.equip", InputConstants.KEY_B, CATEGORY));
	static final KeyMapping MODE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.modes", InputConstants.KEY_N, CATEGORY)); // otro nombre: así no hereda la M guardada en las opciones
	static final KeyMapping MAP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.map", InputConstants.KEY_M, CATEGORY));
	static float ads, oAds, kick, oKick;
	static int reloadStart = -1, reloadTicks, ticks, hitUntil, hitKind;
	static Net.Board board = new Net.Board("", List.of());
	private static double next;
	/** Clic recibido aunque se haya soltado antes de acabar el tick. */
	static boolean clicked;
	private static boolean wasDown;
	private static float pendingPitch, pendingYaw, recover;
	private static ItemStack last = ItemStack.EMPTY;

	/** Fuerza el registro de teclas antes de cargar las opciones. */
	static void init() {}

	public static ItemStack gun() {
		var p = Minecraft.getInstance().player;
		return p != null && p.getMainHandItem().getItem() instanceof GunItem ? p.getMainHandItem() : ItemStack.EMPTY;
	}

	public static float ads(float pt) { return Mth.lerp(pt, oAds, ads); }
	public static float kick(float pt) { return Mth.lerp(pt, oKick, kick); }
	public static boolean overlay(float pt) { return ads(pt) > .75f && GunItem.zoom(gun()) >= 2; }
	public static float zoom(float pt) { return gun().isEmpty() ? 1 : Mth.lerp(ads(pt), 1, GunItem.zoom(gun())); }
	public static float reloadProgress(float pt) { return reloadStart < 0 ? 0 : Math.clamp((ticks + pt - reloadStart) / reloadTicks, 0, 1); }

	static int reserve() {
		var p = Minecraft.getInstance().player;
		var ammo = Armas.ITEMS.get("ammo_" + ((GunItem) gun().getItem()).stats.ammo());
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) { ItemStack s = p.getInventory().getItem(i); if (s.is(ammo)) n += s.getCount(); }
		return n;
	}

	/** La tecla de cambiar de mano (F) aquí sirve para coger del suelo. */
	static void before(Minecraft mc) {
		if (mc.player == null) { slot = 0; return; }
		while (mc.options.keySwapOffhand.consumeClick()) { var e = GunHud.target; if (e != null && e.isAlive() && !mc.player.isSpectator()) take(e); }
	}
	static void take(net.minecraft.world.entity.item.ItemEntity e) { ClientPlayNetworking.send(new Net.Take(e.getId())); }

	/** La rueda se salta las casillas vacías. */
	private static int slot;
	private static void skipEmpty(Minecraft mc) {
		var inv = mc.player.getInventory();
		int now = inv.getSelectedSlot(), step = now - slot == 1 || now - slot == -8 ? 1 : now - slot == -1 || now - slot == 8 ? -1 : 0;
		if (step != 0 && inv.getItem(now).isEmpty()) for (int i = 1; i < 9; i++) { int s = Math.floorMod(now + step * i, 9); if (!inv.getItem(s).isEmpty()) { inv.setSelectedSlot(now = s); break; } }
		slot = now;
	}

	static void tick(Minecraft mc) {
		if (mc.player != null) skipEmpty(mc);
		ticks++;
		while (EQUIP.consumeClick()) if (mc.player != null && !mc.player.isSpectator() && mc.gui.screen() == null) mc.gui.setScreen(new WeaponScreen());
		while (MAP.consumeClick()) if (mc.player != null && mc.gui.screen() == null && MapView.map != null) mc.gui.setScreen(new MapScreen());
		while (MODE.consumeClick()) if (mc.gui.screen() == null && ModeScreen.canOpen(mc)) mc.gui.setScreen(new ModeScreen());
		boolean click = clicked;
		clicked = false;
		oAds = ads; oKick = kick; kick *= .55f;
		ItemStack stack = gun();
		if (mc.player == null || stack.isEmpty()) { ads = 0; reloadStart = -1; wasDown = mc.options.keyAttack.isDown(); last = ItemStack.EMPTY; return; }
		if (last.getItem() != stack.getItem()) { reloadStart = -1; next = ticks + 6; }
		last = stack;
		GunItem item = (GunItem) stack.getItem();
		boolean input = mc.gui.screen() == null && mc.player.isAlive();
		if (reloadStart >= 0 && ticks - reloadStart > reloadTicks + 2) reloadStart = -1;
		boolean aim = input && mc.options.keyUse.isDown() && reloadStart < 0 && !mc.player.isSprinting();
		if (input && mc.options.keyUse.isDown()) mc.player.setSprinting(false);
		ads = Math.clamp(ads + (aim ? GunItem.has(stack, "angled") ? .34f : .25f : -.34f), 0, 1);

		boolean down = input && (click || mc.options.keyAttack.isDown());
		if (click) wasDown = false;
		while (RELOAD.consumeClick()) reload(stack, item);
		if (down && GunItem.ammo(stack) <= 0 && reloadStart < 0) {
			if (!wasDown) mc.player.playSound(com.armas.Sounds.get("empty"), .7f, 1);
			reload(stack, item); // también con el gatillo apretado
		} else if (down && reloadStart < 0 && (item.stats.auto() || !wasDown)) {
			int budget = GunItem.ammo(stack);
			next = Math.max(next, ticks);
			while (next < ticks + 1 && budget-- > 0) {
				shoot(mc, stack, item);
				next += item.stats.interval() * 20;
				if (!item.stats.auto()) break;
			}
		}
		wasDown = down;
		// El retroceso se reparte en varios ticks y vuelve en parte al soltar
		float dp = pendingPitch * .5f, dy = pendingYaw * .5f;
		pendingPitch -= dp; pendingYaw -= dy;
		float back = down ? 0 : recover * .2f;
		recover -= back;
		if (Math.abs(dp) + Math.abs(dy) + Math.abs(back) > 1e-4) {
			mc.player.setXRot(Math.clamp(mc.player.getXRot() - dp + back, -90, 90));
			mc.player.setYRot(mc.player.getYRot() + dy);
		}
	}

	private static void shoot(Minecraft mc, ItemStack stack, GunItem item) {
		ClientPlayNetworking.send(new Net.Fire(mc.player.getYRot(), mc.player.getXRot(), ads > .7f));
		float r = item.recoil(stack) * (mc.player.isCrouching() ? .75f : 1);
		pendingPitch += r * .75f;
		recover = Math.min(recover + r * .35f, 8);
		pendingYaw += (mc.player.getRandom().nextFloat() - .45f) * r * (GunItem.has(stack, "angled") ? .4f : .6f);
		kick = Math.min(1.4f, kick + .45f + r * .15f);
	}

	private static void reload(ItemStack stack, GunItem item) {
		if (reloadStart >= 0 || GunItem.ammo(stack) >= item.magSize(stack) || reserve() == 0) return;
		reloadStart = ticks;
		reloadTicks = item.reloadTicks(stack);
		ClientPlayNetworking.send(new Net.Reload());
	}

	static void hit(int kind) {
		hitKind = kind; hitUntil = ticks + (kind == 2 ? 10 : 5);
		var p = Minecraft.getInstance().player;
		if (p != null) p.playSound(kind == 2 ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.ARROW_HIT_PLAYER, .5f, kind == 0 ? 1.4f : kind == 1 ? 2 : .8f);
	}
}
