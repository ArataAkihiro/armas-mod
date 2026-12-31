package com.armas.client;

import com.armas.Net;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Estelas de las balas. Solo son dibujo: ni entidades ni partículas, y un mensaje por disparo. */
public final class Tracers {
	private static final int MAX = 160;
	private static final double LENGTH = 6, GRAVITY = 9.8 / 400;
	private record Trace(List<Vec3> path, double total, Vec3 muzzle, double speed, double born, float strength, float flash, float spin) {
		/** Punto a cierta distancia; sale de la boca del arma y se junta con la trayectoria real. */
		Vec3 at(double d) {
			double left = d; Vec3 p = path.getLast();
			for (int i = 1; i < path.size(); i++) { double l = path.get(i).distanceTo(path.get(i - 1)); if (left <= l) { p = path.get(i - 1).lerp(path.get(i), l == 0 ? 0 : left / l); break; } left -= l; }
			return p.add(muzzle.scale(Math.max(0, 1 - d / 14)));
		}
	}
	private static final List<Trace> ALL = new ArrayList<>();
	private static int shots;
	private static int drawn;

	static void init() { LevelRenderEvents.COLLECT_SUBMITS.register(Tracers::draw); }
	static void clear() { ALL.clear(); }
	// Para las pruebas
	public static int drawn() { return drawn; }

	private static double now() { var mc = Minecraft.getInstance(); return mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(true); }

	static void add(Net.Trace msg) {
		var mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.level.getEntity(msg.shooter()) instanceof LivingEntity who)) return;
		// Con armas muy rápidas se pinta una de cada dos o tres, como las trazadoras de verdad
		if (!msg.silenced()) { if (ALL.size() >= MAX) ALL.removeFirst(); ALL.add(new Trace(List.of(eye(who), eye(who).add(who.getLookAngle())), 1, side(who), 1, now(), 0, .16f + mc.level.getRandom().nextFloat() * .08f, mc.level.getRandom().nextFloat() * 3)); }
		if (!(who.getMainHandItem().getItem() instanceof com.armas.GunItem q && List.of("r1895", "r45", "s686", "dbs").contains(q.stats.id()))) Shells.eject(who, msg.shots().size() > 1);
		if (msg.every() > 1 && shots++ % msg.every() != 0) return;
		Vec3 eye = eye(who), look = who.getLookAngle();
		for (var v : msg.shots()) {
			Vec3 vel = new Vec3(v.x(), v.y(), v.z()), pos = eye;
			double speed = vel.length(), total = 0;
			List<Vec3> path = new ArrayList<>(List.of(eye));
			for (int i = 0; i < 24; i++) {
				Vec3 to = pos.add(vel);
				var block = mc.level.clip(new ClipContext(pos, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who));
				Vec3 end = block.getLocation();
				var hit = ProjectileUtil.getEntityHitResult(who, pos, end, new AABB(pos, end).inflate(1), e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator(), pos.distanceToSqr(end));
				if (hit != null) end = hit.getEntity().getBoundingBox().inflate(.05).clip(pos, end).orElse(hit.getLocation());
				total += pos.distanceTo(end); path.add(end);
				if (hit != null || block.getType() != HitResult.Type.MISS) break;
				pos = to; vel = vel.add(0, -GRAVITY, 0);
			}
			if (ALL.size() >= MAX) ALL.removeFirst();
			ALL.add(new Trace(path, total, side(who), Math.min(speed, (total + LENGTH) / 2.5), now(), msg.silenced() ? .4f : msg.shots().size() > 1 ? .6f : 1, 0, 0));
		}
	}

	private static Vec3 eye(LivingEntity who) { return who instanceof net.minecraft.world.entity.player.Player p ? who.getEyePosition().add(com.armas.Stance.shift(p, com.armas.Stance.lean(p))) : who.getEyePosition(); }

	/** Desvío de la boca del arma respecto a los ojos; al apuntar, el arma está centrada. */
	private static Vec3 side(LivingEntity who) {
		Vec3 look = who.getLookAngle();
		float aim = who == Minecraft.getInstance().player ? GunClient.ads(1) : 0;
		return new Vec3(-look.z, 0, look.x).normalize().scale(.24 * (1 - aim)).add(0, -.2 + .08 * aim, 0);
	}

	private static void draw(LevelRenderContext ctx) {
		if (ALL.isEmpty() || Minecraft.getInstance().level == null) return;
		double now = now();
		ALL.removeIf(t -> now < t.born || (now - t.born) * t.speed - LENGTH > t.total && now - t.born > 3);
		if (ALL.isEmpty()) return;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		List<Trace> list = List.copyOf(ALL);
		ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.lightning(), (pose, out) -> {
			for (Trace t : list) {
				if (t.flash > 0) { if (now - t.born < 1.1) flare(pose, out, t.at(1).subtract(cam), t.flash, t.spin); continue; }
				double age = now - t.born, head = Math.min(t.total, age * t.speed + 2), tail = Math.max(1.3, age * t.speed + 2 - LENGTH);
				float fade = (float) Math.max(0, 1 - age / 3) * .4f * t.strength;
				if (fade > 0 && head > 1.3) ribbon(pose, out, t.at(1.3), t.at(head), cam, .012, 255, 210, 140, fade * .3f, fade);
				if (head > tail) { ribbon(pose, out, t.at(tail), t.at(head), cam, .05, 255, 190, 90, 0, .55f * t.strength); ribbon(pose, out, t.at(tail), t.at(head), cam, .02, 255, 245, 215, 0, .95f * t.strength); }
			}
		});
		drawn += list.size();
	}

	/** Fogonazo: una estrella de tres puntas dobles mirando a la cámara. */
	private static void flare(PoseStack.Pose pose, VertexConsumer out, Vec3 at, float size, float spin) {
		Vec3 n = at.normalize(), x = n.cross(new Vec3(0, 1, 0)); if (x.lengthSqr() < 1e-6) return;
		x = x.normalize(); Vec3 y = x.cross(n);
		for (int i = 0; i < 6; i++) {
			double a = spin + i * Math.PI / 3, r = size * (i % 2 == 0 ? 1 : .6), w = size * .22;
			Vec3 d = x.scale(Math.cos(a)).add(y.scale(Math.sin(a))), q = x.scale(-Math.sin(a) * w).add(y.scale(Math.cos(a) * w));
			Vec3[] v = {at.subtract(q), at.add(q), at.add(d.scale(r)), at.add(d.scale(r))}; int[] al = {220, 220, 0, 0};
			for (int k = 0; k < 4; k++) out.addVertex(pose, (float) v[k].x, (float) v[k].y, (float) v[k].z).setColor(255, 205, 120, al[k]);
			for (int k = 3; k >= 0; k--) out.addVertex(pose, (float) v[k].x, (float) v[k].y, (float) v[k].z).setColor(255, 205, 120, al[k]);
		}
	}

	/** Tira que siempre mira a la cámara y se ensancha con la distancia para que no desaparezca. */
	private static void ribbon(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 cam, double width, int r, int g, int bl, float alphaA, float alphaB) {
		Vec3 p = a.subtract(cam), q = b.subtract(cam), side = q.subtract(p).cross(p.add(q).scale(.5));
		if (side.lengthSqr() < 1e-8) return;
		side = side.normalize();
		Vec3 s = side.scale(width * (1 + p.length() * .05)), e = side.scale(width * (1 + q.length() * .05));
		int x = (int) (alphaA * 255), y = (int) (alphaB * 255);
		Vec3[] v = {p.subtract(s), p.add(s), q.add(e), q.subtract(e)}; int[] al = {x, x, y, y};
		for (int i = 0; i < 4; i++) out.addVertex(pose, (float) v[i].x, (float) v[i].y, (float) v[i].z).setColor(r, g, bl, al[i]);
		for (int i = 3; i >= 0; i--) out.addVertex(pose, (float) v[i].x, (float) v[i].y, (float) v[i].z).setColor(r, g, bl, al[i]);
	}
}
