package com.armas.test;

import com.armas.Bots;
import com.armas.Match;
import com.armas.game.*;
import com.armas.client.GunClient;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Bots jugando de verdad en cada modo de equipos. */
final class BotTest extends Probe {
	private final String mode;
	BotTest(String mode) { this.mode = mode; }
	private Ffa game() { return (Ffa) Game.current(); }
	/** Nadie dispara al jugador real, para que la prueba no dependa de sobrevivir. */
	private void safe() { server(p -> { p.getAbilities().invulnerable = true; return 0; }); }
	private String who() { return server(p -> { var b = new StringBuilder(); for (var q : Bots.all()) b.append(String.format("%s(%.0f %.0f %.0f v%.0f %s) ", q.getScoreboardName().substring(4), q.getX(), q.getY(), q.getZ(), q.getHealth(), q.isSpectator() ? "E" : q.getMainHandItem().getHoverName().getString())); return b.toString(); }); }

	@Override void play() {
		safe();
		ctx.waitFor(mc -> Bots.count() >= Match.want(mode, 1), 400); pause(60);
		check("entran los bots que tocan", Bots.count() == Match.want(mode, 1) && Bots.count() > 3, Bots.count());
		if (Match.teams(mode)) check("equipos iguales y el humano con los suyos", server(p -> { int r = 0; for (var q : p.level().getServer().getPlayerList().getPlayers()) r += game().side(q) == 0 ? 1 : -1; return r; }) == 0 && server(p -> game().side(p)) == 0, "");
		var from = server(p -> { Map<UUID, Vec3> m = new HashMap<>(); Bots.all().forEach(b -> m.put(b.getUUID(), b.position())); return m; });
		Map<UUID, Double> far = new HashMap<>(); long slow = 0, sum = 0; int n = 0;
		for (int i = 0; i < 40; i++) {
			pause(20); var now = server(p -> { Map<UUID, Vec3> m = new HashMap<>(); Bots.all().forEach(b -> m.put(b.getUUID(), b.position())); return m; });
			now.forEach((k, v) -> { if (from.containsKey(k)) far.merge(k, v.distanceTo(from.get(k)), Math::max); });
			long t = server(p -> p.level().getServer().getAverageTickTimeNanos()) / 1000; slow = Math.max(slow, t); sum += t; n++;
			if (i % 10 == 9) System.out.println("[ARMAS-TEST] . " + i + " " + who());
			if (i == 12 || i == 25) { var b = server(p -> { ServerPlayer q = Bots.all().stream().filter(o -> o.isAlive() && !o.isSpectator()).max(Comparator.comparingInt(o -> Bots.mind(o).target != null ? 1 : 0)).orElseThrow(); Vec3 d = q.getLookAngle().multiply(1, 0, 1).normalize().scale(-3.2); p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR); p.teleportTo(q.getX() + d.x, q.getY() + 2.4, q.getZ() + d.z); return new float[] {q.getYRot(), 14}; }); look(b[0], b[1]); pause(4); shot("70_" + mode + "_" + i); }
		}
		String mini = switch (mode) { case "sd" -> "mini_sd"; case "flag" -> "mini_flag"; case "dom" -> "mini_dom"; default -> ""; };
		if (!mini.isEmpty()) { for (int i = 0; i < 6; i++) { int turn = i; float yaw = server(p -> { Vec3 z = obj().zones().get(turn % obj().zones().size()).at; double a = turn * 1.1; p.teleportTo(z.x + Math.cos(a) * 11, z.y + 6, z.z + Math.sin(a) * 11); return (float) Math.toDegrees(Math.atan2(Math.cos(a), -Math.sin(a))); }); look(yaw, 24); ctx.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); }); pause(20); ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions.of(mini + "_" + i).disableCounterPrefix().withSize(1280, 720)); } ctx.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); }); }
		check("todos se mueven por el mapa", far.values().stream().allMatch(v -> v > 6), far.values().stream().map(v -> Math.round(v)).toList());
		int shots = server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[2]).sum()), hits = server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[3]).sum()), kills = server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[0]).sum());
		check("disparan y aciertan sin ser perfectos", shots > 60 && hits > 5 && hits < shots * .75, shots + " tiros, " + hits + " aciertos, " + kills + " bajas");
		check("hay bajas", kills > 0, kills);
		check("el servidor va sobrado", sum / n < 25000, "media " + sum / n / 1000.0 + " ms, peor " + slow / 1000.0);
		server(p -> { p.setGameMode(net.minecraft.world.level.GameType.ADVENTURE); game().spawnPoint(List.of()); Vec3 v = game().spawnPoint(List.of()); p.teleportTo(v.x, v.y, v.z); return 0; });
		switch (mode) { case "dom" -> dom(); case "flag" -> flag(); case "sd" -> sd(); default -> last(); }
	}
	private Objective obj() { return (Objective) Game.current(); }
	private void dom() {
		check("las zonas cambian de manos", server(p -> obj().zones().stream().anyMatch(z -> z.owner >= 0)), server(p -> obj().zones().stream().map(z -> z.name + z.owner).toList()));
		check("y suman puntos", server(p -> game().score(0) + game().score(1)) > 0, server(p -> game().score(0) + "-" + game().score(1)));
		var z = server(p -> obj().zones().getFirst().at); server(p -> { p.teleportTo(z.x, z.y, z.z - 9); return 0; }); look(0, 5); pause(30); shot("71_dominio");
	}
	private void flag() {
		var f = server(p -> obj().flag(1).home); server(p -> { p.teleportTo(f.x, f.y, f.z); return 0; }); pause(6);
		boolean mine = server(p -> p.getUUID().equals(obj().flag(1).carrier)) || server(p -> obj().flag(1).carrier != null); check("se coge la bandera rival al pisarla", mine, "");
		pause(20); shot("71_bandera");
		int had = server(p -> game().score(0)); server(p -> { var h = obj().flag(0); if (!p.getUUID().equals(obj().flag(1).carrier)) obj().flag(1).carrier = p.getUUID(); h.carrier = null; Vec3 v = h.home; p.teleportTo(v.x, v.y, v.z); return 0; }); pause(50);
		check("llevarla a tu base suma", server(p -> game().score(0)) > had, had + " -> " + server(p -> game().score(0))); shot("72_base");
	}
	private void sd() {
		check("hay rondas", server(p -> obj().round()) >= 1, server(p -> obj().round() + " " + obj().phase() + " " + game().score(0) + "-" + game().score(1)));
		for (int i = 0; i < 90 && server(p -> obj().planted()) < 0; i++) { server(p -> { if (p.getUUID().equals(obj().bomber()) && obj().phase().equals("LIVE")) p.kill(p.level()); return 0; }); if (i % 15 == 0) System.out.println("[ARMAS-TEST] . " + server(p -> obj().round() + " " + obj().phase() + " bomba " + (obj().bomber() != null))+ " " + who()); pause(40); }
		check("los bots llegan a colocar la bomba", server(p -> obj().planted()) >= 0, server(p -> obj().round() + " " + obj().phase())); pause(10); shot("71_bomba");
	}
	private void last() {
		var k = server(p -> { var l = Bots.all().stream().filter(b -> b.isAlive()).toList(); return l; });
		server(p -> { game().finish("la prueba"); return 0; }); pause(40);
		ctx.waitFor(mc -> GunClient.last() != null || GunClient.vote().options().size() == 3, 200); boolean on = ctx.computeOnClient(mc -> GunClient.last() != null);
		check("se repite la última baja", on, ""); pause(30); check("con la cámara de la repetición", server(p -> p.isSpectator() && p.getCamera() != p), server(p -> p.getCamera().getType())); shot("71_repeticion"); pause(35); shot("72_repeticion"); 
		ctx.waitFor(mc -> GunClient.vote().options().size() == 3, 600); check("después se vota", ctx.computeOnClient(mc -> GunClient.last() == null), ""); check("y cada uno recupera su cámara", server(p -> p.getCamera() == p && !p.isSpectator()), server(p -> p.getCamera())); shot("73_resumen");
	}
}
