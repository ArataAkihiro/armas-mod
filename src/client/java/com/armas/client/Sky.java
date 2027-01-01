package com.armas.client;

import com.armas.Net;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** El tiempo que hace, las linternas y la visión nocturna. La luz de las linternas solo existe en cada pantalla. */
public final class Sky {
	private static int kind, lamp, sent; // lamp: 0 nada, 1 linterna, 2 visión nocturna
	private static float battery = 1;
	private static List<Integer> lit = List.of();
	private static final Map<Integer, List<BlockPos>> SPOTS = new HashMap<>();
	public static int kind() { return kind; }
	public static int lamp() { return lamp; }
	public static int spots() { return SPOTS.values().stream().mapToInt(List::size).sum(); }
	static boolean dark() { return kind == 1 || kind == 4; }
	static void set(int k) { kind = k; }
	static void lit(List<Integer> ids) { lit = ids; }
	static void clear() { kind = 0; lamp = 0; sent = 0; lit = List.of(); SPOTS.clear(); battery = 1; }

	static void tick(Minecraft mc) {
		var p = mc.player; if (p == null || mc.level == null) return;
		boolean wet = kind == 2 || kind == 4; float rain = mc.level.getRainLevel(1), to = wet ? 1 : 0;
		if (rain != to) mc.level.setRainLevel(Math.abs(rain - to) < .03f ? to : rain + (to > rain ? .02f : -.05f));
		while (GunClient.LAMP.consumeClick()) if (mc.gui.screen() == null && p.isAlive() && !p.isSpectator()) { lamp = (lamp + 1) % 3; if (lamp == 2 && battery < .1f) lamp = 0; p.playSound(lamp == 2 ? SoundEvents.SPYGLASS_USE : SoundEvents.LEVER_CLICK, .5f, lamp == 0 ? 1.3f : 1.7f); }
		if (!p.isAlive() || p.isSpectator() || Disguise.mine()) lamp = 0;
		if (lamp == 2) { battery -= 1 / 600f; if (battery <= 0) { lamp = 0; p.playSound(SoundEvents.LEVER_CLICK, .5f, .7f); } else p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, false, false, false)); }
		else { battery = Math.min(1, battery + 1 / 900f); if (seeing) p.removeEffect(MobEffects.NIGHT_VISION); }
		seeing = lamp == 2;
		int on = lamp == 1 ? 1 : 0; if (on != sent) { sent = on; ClientPlayNetworking.send(new Net.Lamp(on == 1)); }
		if (p.tickCount % 2 == 0) beams(mc);
	}
	private static boolean seeing;

	private static void beams(Minecraft mc) {
		var all = new ArrayList<>(lit); all.remove((Integer) mc.player.getId()); if (lamp == 1) all.addFirst(mc.player.getId());
		Map<Integer, List<BlockPos>> next = new HashMap<>();
		for (int id : all) {
			if (next.size() >= 8 || !(mc.level.getEntity(id) instanceof LivingEntity e) || !e.isAlive() || e.distanceTo(mc.player) > 60) continue;
			Vec3 a = e.getEyePosition(), d = e.getLookAngle(); var hit = mc.level.clip(new ClipContext(a, a.add(d.scale(24)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
			double far = hit.getLocation().distanceTo(a); List<BlockPos> l = new ArrayList<>();
			if (hit.getType() != HitResult.Type.MISS) l.add(BlockPos.containing(hit.getLocation().subtract(d.scale(.7))));
			if (far > 9) l.add(BlockPos.containing(a.add(d.scale(far * .5))));
			next.put(id, l);
		}
		if (next.equals(SPOTS)) return;
		var keep = new java.util.HashSet<BlockPos>(); next.values().forEach(keep::addAll);
		SPOTS.values().forEach(l -> l.forEach(b -> { if (!keep.contains(b) && mc.level.getBlockState(b).is(Blocks.LIGHT)) mc.level.setBlock(b, Blocks.AIR.defaultBlockState(), 2); }));
		next.values().forEach(l -> l.removeIf(b -> { var s = mc.level.getBlockState(b); if (s.is(Blocks.LIGHT)) return SPOTS.values().stream().noneMatch(o -> o.contains(b)); if (!s.isAir()) return true; mc.level.setBlock(b, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15), 2); return false; }));
		SPOTS.clear(); SPOTS.putAll(next);
	}

	/** Niebla según el tiempo; con visión nocturna se ve algo más lejos. */
	public static void fog(FogData f) {
		if (kind == 0) return;
		float far = switch (kind) { case 3 -> 42; case 2 -> 130; case 4 -> 90; default -> 150; }, near = kind == 3 ? 3 : far * .25f;
		f.environmentalStart = Math.min(f.environmentalStart, near); f.environmentalEnd = Math.min(f.environmentalEnd, far); f.renderDistanceEnd = Math.min(f.renderDistanceEnd, far); f.renderDistanceStart = Math.min(f.renderDistanceStart, near); f.skyEnd = Math.min(f.skyEnd, far); f.cloudEnd = Math.min(f.cloudEnd, far);
		if (kind == 3) f.color.set(.68f, .71f, .74f, 1);
	}
	static void draw(GuiGraphicsExtractor g, int w, int h) {
		if (lamp == 2) {
			g.fill(0, 0, w, h, 0x2430FF70); for (int y = 0; y < h; y += 3) g.fill(0, y, w, y + 1, 0x10000000);
			int s = w / 7; g.fillGradient(0, 0, w, h / 6, 0xB0000000, 0); g.fillGradient(0, h - h / 6, w, h, 0, 0xB0000000);
		}
		if (lamp == 0 && battery >= 1) return;
		String t = lamp == 1 ? "LINTERNA" : "VISIÓN " + Math.round(battery * 100) + "%"; if (lamp == 1 || lamp == 2 || battery < 1) Ui.text(g, t, 12, h - 74, .75f, battery < .2f ? Ui.RED : lamp == 0 ? Ui.GRAY : Ui.WHITE, 0);
	}
}
