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
	static final KeyMapping THROW = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.throw", InputConstants.KEY_G, CATEGORY));
	static final KeyMapping MELEE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.melee", InputConstants.KEY_V, CATEGORY));
	static final KeyMapping FIRE_MODE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.fire_mode", InputConstants.KEY_X, CATEGORY));

	static final KeyMapping GUIDE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.guide", InputConstants.KEY_H, CATEGORY));

	static final KeyMapping LAMP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.lamp", InputConstants.KEY_L, CATEGORY));
	static final KeyMapping PRONE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.prone", InputConstants.KEY_Z, CATEGORY));

	static final KeyMapping LEAN_LEFT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.lean_left", InputConstants.KEY_Q, CATEGORY));
	static final KeyMapping LEAN_RIGHT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.armas.lean_right", InputConstants.KEY_C, CATEGORY));

	// ---- inclinarse, vehículos y vista en tercera persona ----
	private static int sentLean;
	private static net.minecraft.client.CameraType before;
	private static void lean(Minecraft mc, boolean free) {
		// La Q de Minecraft tira lo que llevas en la mano: aquí es para inclinarse
		if (mc.options.keyDrop.same(LEAN_LEFT)) while (mc.options.keyDrop.consumeClick()) {}
		boolean can = free && !prone && slide == 0 && mc.gui.screen() == null && !Disguise.mine();
		int dir = !can ? 0 : (LEAN_RIGHT.isDown() ? 1 : 0) - (LEAN_LEFT.isDown() ? 1 : 0);
		if (dir != 0) mc.player.setSprinting(false);
		com.armas.Stance.myLean = dir;
		if (dir != sentLean) { sentLean = dir; ClientPlayNetworking.send(new Net.Lean(dir)); }
	}
	static com.armas.Vehicle vehicle() { var p = Minecraft.getInstance().player; return p != null && p.getVehicle() instanceof com.armas.Vehicle v ? v : null; }
	private static com.armas.Vehicle riding;
	private static void drive(Minecraft mc) {
		var v = vehicle();
		if (v != riding) { riding = v; if (v != null) mc.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.empty(), false); } // el aviso de Minecraft para bajarse sobra: ya lo dice la ayuda
		 boolean on = v != null && !v.plane() && v.getControllingPassenger() == mc.player && mc.gui.screen() == null; var o = mc.options;
		com.armas.Vehicle.gas = on ? (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0) : 0;
		com.armas.Vehicle.wheel = on ? (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0) : 0;
		com.armas.Vehicle.brake = on && o.keyJump.isDown();
		boolean outside = v != null && v.plane() || Disguise.mine(); // desde fuera se ve el avión, y tu disfraz
		if (outside && before == null) { before = o.getCameraType(); o.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK); }
		if (!outside && before != null) { o.setCameraType(before); before = null; }
	}
	/** Vehículo al que se puede subir ahora mismo. */
	static com.armas.Vehicle nearby(Minecraft mc) {
		var p = mc.player;
		if (p == null || p.isPassenger() || p.isSpectator() || !p.isAlive() || downed()) return null;
		return mc.level.getEntitiesOfClass(com.armas.Vehicle.class, p.getBoundingBox().inflate(2.2), v -> !v.plane() && v.getPassengers().size() < v.kind.seats().length).stream().min(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(p))).orElse(null);
	}

	// ---- tumbarse y deslizarse ----
	private static final int SLIDE = 12;
	private static boolean prone, wasShift, sentDown;
	private static int slide, slideReady;
	private static net.minecraft.world.phys.Vec3 slideDir = net.minecraft.world.phys.Vec3.ZERO;
	static boolean prone() { return prone; }
	private static void stance(Minecraft mc) {
		var p = mc.player;
		boolean shift = mc.options.keyShift.isDown(), free = p.isAlive() && !p.isSpectator() && !downed() && !p.isFallFlying() && !p.isPassenger() && !p.isInWater();
		while (PRONE.consumeClick()) if (mc.gui.screen() == null && free && (prone || p.onGround())) prone = !prone;
		if (!free || mc.gui.screen() == null && mc.options.keyJump.isDown()) { prone = false; slide = 0; }
		if (shift && !wasShift && free && p.isSprinting() && p.onGround() && ticks >= slideReady && mc.gui.screen() == null) {
			var v = p.getDeltaMovement().multiply(1, 0, 1);
			slideDir = (v.lengthSqr() > 1e-4 ? v : p.getLookAngle().multiply(1, 0, 1)).normalize(); slide = SLIDE; slideReady = ticks + 30; prone = false;
			p.playSound(SoundEvents.SAND_STEP, .8f, .7f);
		}
		wasShift = shift;
		lean(mc, free);
		if (slide > 0) { var v = slideDir.scale(.12 + .42 * slide-- / SLIDE); p.setDeltaMovement(v.x, p.getDeltaMovement().y, v.z); }
		boolean now = prone || slide > 0;
		com.armas.Stance.mine = now;
		if (now != sentDown) { sentDown = now; ClientPlayNetworking.send(new Net.Down(now)); }
	}

	// ---- marcadores del mundo, repetición y sacudida ----
	static List<Net.Pin> pins = List.of(); static Net.Status status = new Net.Status(0, 0, -1, 0, ""); private static Net.Final last2;
	public static List<Net.Pin> pins() { return pins; }
	public static Net.Status status() { return status; }
	public static Net.Boss boss = new Net.Boss("", 0);
	public static Net.Boss boss() { return boss; }
	/** La repetición en curso, o null. */
	public static Net.Final last() { return last2; }
	static void last(Net.Final f) { last2 = f.on() ? f : null; }
	private static float jolt; private static int joltAt = -99; private static boolean acting;
	static void jolt(double x, double z) {
		var p = Minecraft.getInstance().player; if (p == null || !Prefs.me.shake) return;
		double a = Math.toRadians(p.getYRot()), dx = x - p.getX(), dz = z - p.getZ(), side = dx * Math.cos(a) + dz * Math.sin(a);
		jolt = side > 0 ? 3.2f : -3.2f; joltAt = ticks;
	}
	public static float jolt(float pt) { float t = ticks + pt - joltAt; return t > 7 || t < 0 ? 0 : jolt * (1 - t / 7) * Mth.cos(t * .9f); }
	public static float sensitivity() { return ads < .5f ? 1 : (GunItem.zoom(gun()) >= 2 ? Prefs.me.scope : Prefs.me.aim) / 100f; }
	/** Rueda pulsada: señalar. F mantenida: acción del modo. */
	private static void signals(Minecraft mc) {
		while (mc.options.keyPickItem.consumeClick()) if (mc.gui.screen() == null && !mc.player.isSpectator()) ClientPlayNetworking.send(new Net.Point());
		boolean on = mc.gui.screen() == null && mc.options.keySwapOffhand.isDown();
		if (on != acting) { acting = on; ClientPlayNetworking.send(new Net.Act(on)); }
	}

	// ---- votación ----
	static Net.VoteState vote = new Net.VoteState(List.of(), List.of(), -1, 0);
	public static Net.VoteState vote() { return vote; }

	// ---- modos de disparo ----
	static boolean hasModes(com.armas.GunStats s) { return modes(s).size() > 1; }
	private static final int AUTO = 0, BURST = 1, SINGLE = 2;
	private static final String[] MODES = {"AUTO", "RÁFAGA", "TIRO A TIRO"};
	private static final java.util.Map<String, Integer> CHOSEN = new java.util.HashMap<>();
	private static int burst;
	private static List<Integer> modes(com.armas.GunStats s) {
		if (s.id().equals("m16a4") || s.id().equals("mk47")) return List.of(SINGLE, BURST);
		if (!s.auto()) return List.of(SINGLE);
		return s.cls().equals("ar") || s.cls().equals("smg") ? List.of(AUTO, BURST, SINGLE) : List.of(AUTO, SINGLE);
	}
	private static int mode(com.armas.GunStats s) { return CHOSEN.getOrDefault(s.id(), modes(s).getFirst()); }
	/** Texto para el marcador de munición. */
	public static String modeName() { return gun().isEmpty() ? "" : MODES[mode(((GunItem) gun().getItem()).stats)]; }

	// ---- destello, resumen y derribado ----
	static int flashUntil, flashTicks;
	static Net.Summary summary; static long summaryAt;
	static void flash(int n) { flashTicks = Math.max(1, n); flashUntil = ticks + n; }
	static void summary(Net.Summary s) { summary = s; summaryAt = System.currentTimeMillis(); }
	public static boolean summaryShown() { return summary != null && System.currentTimeMillis() - summaryAt < 11000; }
	public static float flashLeft(float pt) { return Math.clamp((flashUntil - ticks - pt) / flashTicks, 0, 1); }
	static boolean downed() { var p = Minecraft.getInstance().player; return p != null && p.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) < .04; }

	static void hand(boolean grenade) {
		var p = Minecraft.getInstance().player;
		if (p == null || p.isSpectator() || !p.isAlive() || downed()) return;
		boolean has = false;
		for (int i = 5; i < 9; i++) has |= grenade ? p.getInventory().getItem(i).getItem() instanceof com.armas.ThrowItem : p.getInventory().getItem(i).getItem() instanceof com.armas.MeleeItem;
		if (!has) return;
		p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ClientPlayNetworking.send(new Net.Hand(grenade));
	}

	private static int tailAt;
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
		if (mc.player == null) { slot = 0; prone = sentDown = com.armas.Stance.mine = false; slide = 0; com.armas.Stance.myLean = sentLean = 0; if (before != null) { mc.options.setCameraType(before); before = null; } return; }
		stance(mc); drive(mc); Disguise.keys(mc); signals(mc);
		if (!vote.options().isEmpty() && mc.gui.screen() == null) for (int i = 0; i < vote.options().size(); i++) while (mc.options.keyHotbarSlots[i].consumeClick()) ClientPlayNetworking.send(new Net.Vote(i));
		while (mc.options.keySwapOffhand.consumeClick()) {
			if (!acting) { acting = true; ClientPlayNetworking.send(new Net.Act(true)); } // un toque rápido también cuenta
			var e = GunHud.target; var v = nearby(mc);
			if (vehicle() != null) ClientPlayNetworking.send(new Net.Ride(-1));
			else if (e != null && e.isAlive() && !mc.player.isSpectator() && (v == null || e.distanceTo(mc.player) < 4)) take(e);
			else if (v != null) ClientPlayNetworking.send(new Net.Ride(v.getId()));
		}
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
		boolean play = mc.gui.screen() == null;
		while (GUIDE.consumeClick()) if (play && mc.player != null) KeyGuide.toggle();
		while (THROW.consumeClick()) if (play) { reloadStart = -1; hand(true); }
		while (MELEE.consumeClick()) if (play) { reloadStart = -1; hand(false); }
		boolean click = clicked;
		clicked = false;
		oAds = ads; oKick = kick; kick *= .55f;
		ItemStack stack = gun();
		if (mc.player == null || stack.isEmpty()) { ads = 0; reloadStart = -1; wasDown = mc.options.keyAttack.isDown(); last = ItemStack.EMPTY; return; }
		if (last.getItem() != stack.getItem()) { reloadStart = -1; next = ticks + 6; burst = 0; }
		last = stack;
		GunItem item = (GunItem) stack.getItem();
		boolean input = mc.gui.screen() == null && mc.player.isAlive() && !downed() && !com.armas.Vehicle.busy(mc.player);
		if (reloadStart >= 0 && ticks - reloadStart > reloadTicks + 2) reloadStart = -1;
		boolean aim = input && mc.options.keyUse.isDown() && reloadStart < 0 && !mc.player.isSprinting();
		if (input && mc.options.keyUse.isDown()) mc.player.setSprinting(false);
		ads = Math.clamp(ads + (aim ? GunItem.has(stack, "angled") ? .34f : .25f : -.34f), 0, 1);

		boolean down = input && (click || mc.options.keyAttack.isDown());
		if (click) wasDown = false;
		while (RELOAD.consumeClick()) reload(stack, item);
		while (FIRE_MODE.consumeClick()) { var all = modes(item.stats); if (all.size() > 1) { CHOSEN.put(item.stats.id(), all.get((all.indexOf(mode(item.stats)) + 1) % all.size())); burst = 0; mc.player.playSound(com.armas.Sounds.get("empty"), .5f, 1.6f); } }
		int mode = mode(item.stats);
		if (!input || reloadStart >= 0 || GunItem.ammo(stack) <= 0) burst = 0; else if (mode == BURST && down && !wasDown && burst == 0) burst = 3;
		if (down && GunItem.ammo(stack) <= 0 && reloadStart < 0) {
			if (!wasDown) mc.player.playSound(com.armas.Sounds.get("empty"), .7f, 1);
			reload(stack, item); // también con el gatillo apretado
		} else if (reloadStart < 0 && (mode == BURST ? burst > 0 : down && (mode == AUTO || !wasDown))) {
			int budget = GunItem.ammo(stack);
			next = Math.max(next, ticks);
			while (next < ticks + 1 && budget-- > 0) {
				shoot(mc, stack, item);
				next += item.stats.interval() * 20;
				if (mode == SINGLE) break;
				if (mode == BURST && --burst == 0) { next += 3; break; }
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
		boolean quiet = GunItem.has(stack, "silencer") || item.stats.id().equals("vss"); // el propio disparo suena al momento, sin esperar al servidor
		mc.player.playSound(com.armas.Sounds.get(com.armas.Sounds.shot(item.stats, quiet)), quiet ? .6f : 1, .97f + mc.player.getRandom().nextFloat() * .06f);
		if (!quiet && ticks - tailAt > 4) { tailAt = ticks; mc.player.playSound(com.armas.Sounds.get(com.armas.Sounds.indoors(mc.player) ? "tail_in" : "tail_out"), .55f, 1); }
		float r = item.recoil(stack) * (mc.player.getPose() == net.minecraft.world.entity.Pose.SWIMMING ? .55f : mc.player.isCrouching() ? .75f : 1);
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
