package com.armas.test;

import com.armas.Bots;
import com.armas.Vehicle;
import com.armas.game.*;
import java.util.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Bots que cogen un coche en la isla y llegan lejos con él. */
final class DriveTest extends Probe {
	@Override void play() {
		if (!((Royale) Game.current()).state().equals("COUNTDOWN")) server(p -> { Game.request(p, "royale"); return 0; }); ctx.waitFor(mc -> Game.current() instanceof Royale r && r.state().equals("COUNTDOWN"), 1200);
		Royale r = (Royale) Game.current(); ctx.waitFor(mc -> Bots.count() == 11, 400); server(p -> { r.skip(); return 0; }); pause(40); server(p -> { p.setGameMode(GameType.SPECTATOR); return 0; });
		for (int i = 0; i < 30 && server(p -> Bots.all().stream().anyMatch(b -> b.isPassenger() || b.isFallFlying())); i++) pause(40);
		var cars = server(p -> r.cars().stream().filter(v -> !v.kind.id().equals("barca")).limit(4).toList()); var bots = server(p -> Bots.all().stream().filter(b -> b.isAlive() && !b.isSpectator()).limit(4).toList()); Map<Vehicle, Vec3> from = new HashMap<>();
		server(p -> { for (int i = 0; i < 4; i++) { var b = bots.get(i); var v = cars.get(i); from.put(v, v.position()); b.getAbilities().invulnerable = true; b.getInventory().setItem(0, com.armas.Armas.loaded((com.armas.GunItem) com.armas.Armas.ITEMS.get("m416"))); com.armas.Inv.select(b, 0); b.teleportTo(v.getX() + 2, v.getY() + .5, v.getZ()); Bots.mind(b).forget(); } for (var b : Bots.all()) if (!bots.contains(b)) b.kill(b.level()); return 0; });
		double[] far = new double[4]; int rode = 0; boolean pic = false;
		for (int i = 0; i < 40; i++) { pause(20); server(p -> { for (var b : bots) { var m = Bots.mind(b); if (!b.isPassenger() && b.isAlive() && (m.goal == null || m.goal.distanceTo(b.position()) < 32)) { Vec3 v = r.afar(b); if (v != null) m.go(v); } } for (int k = 0; k < 4; k++) far[k] = Math.max(far[k], cars.get(k).position().distanceTo(from.get(cars.get(k)))); return 0; }); rode = Math.max(rode, server(p -> (int) bots.stream().filter(b -> b.isPassenger()).count()));
			var q = server(p -> bots.stream().filter(b -> b.isPassenger() && ((Vehicle) b.getVehicle()).pace() > .3).findFirst().orElse(null)); if (q != null && !pic) { pic = true; float y = server(p -> { Vec3 d = q.getVehicle().getLookAngle().multiply(1, 0, 1).normalize().scale(-8); p.teleportTo(q.getX() + d.x, q.getY() + 4, q.getZ() + d.z); return q.getVehicle().getYRot(); }); look(y, 20); pause(3); shot("d_conduce"); } }
		System.out.println("[ARMAS-TEST] . " + server(p -> bots.stream().map(b -> { var m = Bots.mind(b); int i = bots.indexOf(b); return b.getScoreboardName() + " " + b.gameMode() + " vivo " + b.isAlive() + " en " + b.blockPosition().toShortString() + " coche " + cars.get(i).blockPosition().toShortString() + " " + cars.get(i).kind.id() + " " + cars.get(i).health() + " meta " + m.goal + " ve " + (m.target != null) + " arma " + b.getMainHandItem() + " viaja " + r.travels(b); }).toList()));
		check("los bots cogen coches", rode >= 2, rode); check("y recorren un buen trecho", Arrays.stream(far).filter(v -> v > 30).count() >= 2, Arrays.toString(far));
	}
}
