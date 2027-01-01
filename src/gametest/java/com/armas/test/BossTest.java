package com.armas.test;

import com.armas.Boss;
import com.armas.Nav;
import com.armas.game.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Cada jefe: su cuerpo, su ataque y su punto débil. */
final class BossTest extends Probe {
	private final int part;
	BossTest(int part) { this.part = part; }
	private Zombies g;
	private void aim(Vec3 to) { double[] a = server(p -> { Vec3 d = to.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); }
	private void wipe() { server(p -> { for (var z : List.copyOf(g.alive())) z.discard(); return 0; }); pause(4); }
	private float hurt(Boss b, Vec3 from, float n) { return server(p -> { Vec3 was = p.position(); p.teleportTo(from.x, from.y, from.z); float hp = b.getHealth(); b.hurtServer(p.level(), p.level().damageSources().playerAttack(p), n); p.teleportTo(was.x, was.y, was.z); return hp - b.getHealth(); }); }
	@Override void play() {
		g = (Zombies) Game.current(); g.quiet = true; server(p -> { g.openAll(); return 0; }); pause(20); wipe();
		// El hueco más despejado, para que quepan los ataques largos
		Vec3 here = server(p -> g.centers().stream().max(Comparator.comparingInt(v -> Nav.of(p.level()).around(v, 9).size())).orElseThrow());
		for (Boss.Kind k : Boss.Kind.values()) {
			if (k == Boss.Kind.MITAD || k == Boss.Kind.NIDO || part == 1 != k.ordinal() < 6) continue;
			Vec3 mine = server(p -> { var l = Nav.of(p.level()).around(here, 8).stream().map(c -> Vec3.atBottomCenterOf(c)).filter(v -> p.level().clip(new net.minecraft.world.level.ClipContext(here.add(0, 1.5, 0), v.add(0, 1.5, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() == net.minecraft.world.phys.HitResult.Type.MISS).toList(); return l.stream().min(Comparator.comparingDouble(v -> Math.abs(v.distanceTo(here) - 6.5))).orElse(here.add(5, 0, 0)); });
			Boss b = server(p -> { p.setHealth(20); p.teleportTo(mine.x, mine.y, mine.z); Boss q = g.call(k, here); q.setNoAi(true); Vec3 d = mine.subtract(here); float y = (float) Math.toDegrees(Math.atan2(-d.x, d.z)) + 18; q.setYRot(y); q.setYBodyRot(y); q.setYHeadRot(y); return q; });
			aim(here.add(0, k.h * .5, 0)); pause(8); aim(here.add(0, k.h * .5, 0)); pause(3); shot("jefe_" + k.name().toLowerCase());
			check(k.title + ": tamaño propio", server(p -> Math.abs(b.getBbHeight() - k.h) < .05), server(p -> b.getBbHeight()));
			if (k == Boss.Kind.TITAN) { wipe(); continue; } // el Titán lo mueve el final de la partida
			server(p -> { b.setNoAi(false); return 0; });
			Set<Integer> acts = new TreeSet<>(); float lost = 0; int most = 0;
			for (int i = 0; i < 70; i++) {
				pause(4); if (!server(p -> b.isAlive())) break;
				int act = server(p -> b.act()); if (acts.add(act) && act > 0 && act != Boss.BURIED) { aim(server(p -> b.position()).add(0, k.h * .5, 0)); pause(2); shot("ataca_" + k.name().toLowerCase() + "_" + act); }
				lost += server(p -> { float h = 20 - p.getHealth(); p.setHealth(20); if (p.distanceTo(b) > 14 || p.distanceTo(b) < 1.5) p.teleportTo(mine.x, mine.y, mine.z); return h; }); most = Math.max(most, server(p -> g.alive().size()));
			}
			check(k.title + ": usa su ataque", acts.size() > 1 || k == Boss.Kind.BUZO || k == Boss.Kind.SIAMESES, acts); check(k.title + ": hace daño sin matar de golpe", lost > 0, Math.round(lost) + " en 18 s");
			check(k.title + ": sigue en pie y no llena la sala", server(p -> b.isAlive()) && most < 14, most);
			if (server(p -> b.isAlive())) weak(k, b);
			wipe();
		}
		if (part == 1) return;
		// Con las rondas de verdad
		check("no se repiten hasta salir todos", server(p -> { Set<Boss.Kind> s = new HashSet<>(); for (int i = 1; i < 11; i++) if (i % 5 != 0) s.add(g.next(i)); return s.size(); }) == 8, "");
		check("cada cinco, uno grande", server(p -> List.of(g.next(5), g.next(10), g.next(15), g.next(20)).stream().distinct().count()) == 4, "");
		server(p -> { p.getAbilities().invulnerable = true; g.quiet = false; g.skipTo(4); return 0; });
		boolean seen = false; for (int i = 0; i < 40 && !seen; i++) { pause(10); seen = server(p -> g.boss() != null && g.boss().kind() == Boss.Kind.LOCOMOTORA); }
		check("en la ronda 5 sale La Locomotora", seen, server(p -> g.round() + " " + g.boss())); pause(10);
		check("con su barra de vida", ctx.computeOnClient(mc -> com.armas.client.GunClient.boss.name().equals("LA LOCOMOTORA")), ctx.computeOnClient(mc -> com.armas.client.GunClient.boss)); shot("ronda5");
		int pts = server(p -> g.points(p)); server(p -> { g.boss().kill(p.level()); return 0; }); pause(6); check("matarlo da puntos", server(p -> g.points(p)) > pts + 100, pts + " -> " + server(p -> g.points(p)));
		server(p -> { g.skipTo(6); return 0; }); pause(30); int max = 0; for (int i = 0; i < 60; i++) { pause(20); server(p -> { for (var z : List.copyOf(g.alive())) z.kill(p.level()); return 0; }); max = Math.max(max, server(p -> g.round())); if (max > 7) break; }
		check("la ronda acaba y empieza la siguiente", max > 7, max);
	}
	private void weak(Boss.Kind k, Boss b) {
		Vec3 look = server(p -> { b.setNoAi(true); double a = Math.toRadians(b.yBodyRot); return new Vec3(-Math.sin(a), 0, Math.cos(a)); }), at = server(p -> b.position()); pause(12);
		if (k == Boss.Kind.PORTERO) { server(p -> { b.act(0); return 0; }); float f = hurt(b, at.add(look.scale(2)), 10); pause(12); float r = hurt(b, at.subtract(look.scale(2)), 10); check("la puerta para las balas de frente", f < 2 && r > 5, f + " / " + r); }
		if (k == Boss.Kind.LOCOMOTORA) { server(p -> { b.act(0); return 0; }); float a = hurt(b, at.add(look.scale(2)), 10); pause(12); server(p -> { b.act(Boss.STUN); return 0; }); float c = hurt(b, at.add(look.scale(2)), 10); check("aturdida recibe más", c > a * 2, a + " / " + c); }
		if (k == Boss.Kind.SIAMESES) { int n = server(p -> { b.kill(p.level()); return 0; }); pause(4); check("al caer se separan", server(p -> g.alive().stream().filter(z -> z instanceof Boss q && q.kind() == Boss.Kind.MITAD).count()) == 2, ""); pause(20); shot("mitades"); }
		if (k == Boss.Kind.TITIRITERO) { long h = server(p -> g.alive().stream().filter(z -> z != b && z.isAlive()).count()); float a = hurt(b, at.add(look.scale(2)), 10); check("con marionetas no se le puede herir", h > 0 && a == 0, h + " " + a); server(p -> { for (var z : List.copyOf(g.alive())) if (z != b) z.kill(p.level()); return 0; }); server(p -> { b.setNoAi(false); return 0; }); pause(14); a = hurt(b, at.add(look.scale(2)), 10); check("sin ellas, sí", a > 0, a); }
		if (k == Boss.Kind.COLMENAR) check("pone nidos", server(p -> g.alive().stream().anyMatch(z -> z instanceof Boss q && q.kind() == Boss.Kind.NIDO)), "");
	}
}
