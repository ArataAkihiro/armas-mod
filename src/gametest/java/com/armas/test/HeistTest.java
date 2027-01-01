package com.armas.test;

import com.armas.Bots;
import com.armas.client.GunClient;
import com.armas.game.*;
import java.util.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** El atraco entero: a pie por las fases, y luego un rato con los bots a su aire. */
final class HeistTest extends Probe {
	private Heist g() { return (Heist) Game.current(); }
	private void aim(Vec3 to) { double[] a = server(p -> { Vec3 d = to.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); }
	private void go(Vec3 v) { server(p -> { p.setGameMode(GameType.ADVENTURE); p.getAbilities().invulnerable = true; p.teleportTo(v.x, v.y, v.z); return 0; }); pause(8); }
	private void view(String n, double x, double y, double z, double tx, double ty, double tz) { server(p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(g().field().cx + x, Field.Y + y, z); return 0; }); pause(16); aim(new Vec3(g().field().cx + tx, Field.Y + ty, tz)); pause(5); shot(n); }
	private void hold(int n) { ctx.getInput().holdKeyFor(o -> o.keySwapOffhand, n); pause(4); }
	private String who() { return server(p -> { var b = new StringBuilder(); for (var q : Bots.all()) b.append(String.format("%s%d(%.0f %.0f %.0f%s) ", q.getScoreboardName().substring(4, 6), g().side(q), q.getX() - g().field().cx, q.getY() - 64, q.getZ(), q.isSpectator() ? " E" : "")); return b.toString(); }); }
	@Override void play() {
		server(p -> { p.getAbilities().invulnerable = true; return 0; }); ctx.waitFor(mc -> Bots.count() == 8, 500); pause(30);
		check("dos compañeros y seis guardias", server(p -> Bots.all().stream().filter(b -> g().side(b) == 0).count()) == 2, who()); check("hay coche", server(p -> g().vans().size()) == 1, "");
		check("se sube a los despachos andando", server(p -> { var f = g().field(); return f.musts.stream().allMatch(f::reachable); }), server(p -> { var f = g().field(); return f.musts.stream().filter(b -> !f.reachable(b)).toList(); }));
		shot("h0_inicio"); view("h1_avenida", -38, 12, 8, 6, 2, -12); card("mini_a"); view("h2_vestibulo", 0, 4, -14, 0, 2, -30); card("mini_b"); view("h3_arriba", -18, 8, -20, 10, 6, -26);
		int lives = server(p -> g().lives()); go(server(p -> Vec3.atBottomCenterOf(new net.minecraft.core.BlockPos(g().field().cx, 64, -17)))); check("entrar pasa de fase", server(p -> g().phase()) == Heist.Phase.CARD, server(p -> g().phase())); shot("h4_dentro");
		go(server(p -> g().place())); hold(36); check("la tarjeta se coge con F", server(p -> g().phase()) == Heist.Phase.DRILL, server(p -> g().phase()));
		go(server(p -> g().place())); aim(server(p -> g().place()).add(0, 1, -2)); hold(46); pause(20); check("el taladro trabaja", ctx.computeOnClient(mc -> GunClient.status().text()).contains("Aguantad"), ctx.computeOnClient(mc -> GunClient.status())); shot("h5_taladro");
		for (int i = 0; i < 16 && !server(p -> g().jammed()); i++) pause(40); check("se atasca", server(p -> g().jammed()), ""); shot("h6_atasco"); go(server(p -> g().place())); hold(46); check("y se arregla", server(p -> !g().jammed()), ""); System.out.println("[ARMAS-TEST] . " + who());
		long most = 0; for (int i = 0; i < 20 && most < 4; i++) { pause(20); most = Math.max(most, server(p -> Bots.all().stream().filter(b -> g().side(b) == 1 && !b.isSpectator()).count())); } check("la policía llega por oleadas", most >= 4, most); if (server(p -> g().jammed())) { go(server(p -> g().place())); hold(46); }
		server(p -> { g().hurryDrill(); return 0; }); pause(30); check("se abre la cámara", server(p -> g().phase()) == Heist.Phase.LOOT, server(p -> g().phase())); shot("h7_camara");
		for (int i = 0; i < 12 && server(p -> g().phase()) == Heist.Phase.LOOT; i++) { if (server(p -> g().loose().isEmpty())) { pause(40); continue; } go(server(p -> g().loose().getFirst())); if (i == 0) shot("h8_bolsa"); go(server(p -> g().vans().getFirst().position().add(0, 0, 2.6))); pause(6); }
		check("todas las bolsas al coche", server(p -> g().phase()) == Heist.Phase.ESCAPE, server(p -> g().saved() + "/" + g().total())); shot("h9_huida");
		server(p -> { p.startRiding(g().vans().getFirst()); return 0; }); for (int i = 0; i < 25 && server(p -> g().vans().getFirst().getPassengers().size()) < 2; i++) pause(40); check("los compañeros se suben", server(p -> g().vans().getFirst().getPassengers().size()) >= 2, server(p -> g().vans().getFirst().getPassengers().size()) + " " + who()); shot("h10_coche");
		look(-90, 5); ctx.getInput().holdKeyFor(o -> o.keyUp, 30); shot("h11_en_marcha"); server(p -> { p.stopRiding(); return 0; }); go(server(p -> g().exit())); server(p -> { for (var b : Bots.all()) if (g().side(b) == 0) { b.stopRiding(); Vec3 e = g().exit(); b.teleportTo(e.x, e.y, e.z); } return 0; }); pause(20);
		check("salir gana", server(p -> g().phase()) == Heist.Phase.OVER && ctx.computeOnClient(mc -> GunClient.summaryShown()), server(p -> g().phase())); shot("h12_fin");
		ctx.waitFor(mc -> g().phase() == Heist.Phase.ENTER, 900); pause(30); check("y se puede repetir", server(p -> g().vans().size()) == 1, "");
		// Los bots solos: la persona mira
		server(p -> { p.kill(p.level()); return 0; }); pause(30); server(p -> { p.setGameMode(GameType.SPECTATOR); return 0; }); var best = Heist.Phase.ENTER; long slow = 0;
		for (int i = 0; i < 90 && best.ordinal() < 4; i++) { pause(40); server(p -> { for (var b : Bots.all()) if (g().side(b) == 0) { b.getAbilities().invulnerable = true; b.setHealth(20); } if (g().phase() == Heist.Phase.DRILL) g().hurryDrill(); return 0; }); var f = server(p -> g().phase()); if (f != Heist.Phase.OVER && f.ordinal() > best.ordinal()) best = f; slow = Math.max(slow, server(p -> p.level().getServer().getAverageTickTimeNanos()) / 1000); if (i % 6 == 5) System.out.println("[ARMAS-TEST] . " + f + " " + server(p -> g().saved() + "/" + g().total() + " suelo " + g().loose()) + " " + who() + server(p -> Bots.all().stream().filter(b -> g().side(b) == 0).map(b -> "meta " + Bots.mind(b).goal + " quieto " + Bots.mind(b).still).toList())); }
		check("los compañeros avanzan por su cuenta", best.ordinal() >= 4, best); check("el servidor va sobrado", slow < 30000, slow / 1000.0 + " ms");
	}
}
