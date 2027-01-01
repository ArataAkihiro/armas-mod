package com.armas.test;

import com.armas.Bots;
import com.armas.Match;
import com.armas.Net;
import com.armas.client.*;
import com.armas.game.*;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Lo nuevo de la 0.14: bots en los demás modos, jefe final, objetos grandes, panel y ajustes. */
final class FinalTest extends Probe {
	private final String what;
	FinalTest(String what) { this.what = what; if (what.equals("zombies")) Match.bots = 3; }
	private void log(String s) { System.out.println("[ARMAS-TEST] . " + s); }
	@Override void play() { switch (what) { case "royale" -> royale(); case "prop" -> prop(); case "zombies" -> zombies(); default -> ui(); } }
	private void aim(Vec3 to) { double[] a = server(p -> { Vec3 d = to.subtract(p.getEyePosition()); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); }
	private void follow(ServerPlayer q, String name) { server(p -> { Vec3 d = q.getLookAngle().multiply(1, 0, 1).normalize().scale(-3.4); p.setGameMode(GameType.SPECTATOR); p.teleportTo(q.getX() + d.x, q.getY() + 2.6, q.getZ() + d.z); return 0; }); pause(6); aim(q.getEyePosition()); pause(3); shot(name); }

	private void royale() {
		Royale g = (Royale) Game.current();
		if (!g.state().equals("COUNTDOWN")) server(p -> { Game.request(p, "royale"); return 0; }); ctx.waitFor(mc -> Game.current() instanceof Royale r && r.state().equals("COUNTDOWN"), 1200);
		Royale r = (Royale) Game.current();
		ctx.waitFor(mc -> Bots.count() == 11, 400); check("se llena de bots", Bots.count() == 11, Bots.count()); server(p -> { r.skip(); return 0; }); pause(60); shot("80_avion");
		check("los bots van en el avión", server(p -> Bots.all().stream().anyMatch(b -> b.isPassenger())), "");
		ctx.getInput().holdKeyFor(o -> o.keyJump, 6); pause(20); server(p -> { p.getAbilities().invulnerable = true; return 0; });
		for (int i = 0; i < 24 && server(p -> Bots.all().stream().anyMatch(b -> b.isPassenger() || b.isFallFlying())); i++) pause(40);
		check("todos aterrizan", server(p -> Bots.all().stream().noneMatch(b -> b.isPassenger() || b.isFallFlying())), server(p -> Bots.all().stream().map(b -> b.blockPosition().toShortString() + (b.isFallFlying() ? "*" : "")).toList()));
		long most = 0; int armed = 0;
		for (int i = 0; i < 26; i++) {
			pause(40); most = Math.max(most, server(p -> p.level().getServer().getAverageTickTimeNanos()) / 1000);
			armed = Math.max(armed, server(p -> (int) Bots.all().stream().filter(b -> b.getMainHandItem().getItem() instanceof com.armas.GunItem).count()));
			if (i % 8 == 7) { log(r.state() + " fase " + r.phase() + " cajas " + r.crates().size() + " " + server(p -> Bots.all().stream().map(b -> b.getScoreboardName().substring(4) + "(" + b.blockPosition().toShortString() + (b.isAlive() && !b.isSpectator() ? " " + b.getMainHandItem().getHoverName().getString() : " X") + ")").toList())); server(p -> { if (p.isAlive()) p.setHealth(20); return 0; }); }
			if (i == 9 || i == 20) { var q = server(p -> Bots.all().stream().filter(b -> b.isAlive() && !b.isSpectator()).findFirst().orElse(null)); if (q != null) { follow(q, "81_bot_" + i); server(p -> { p.setGameMode(GameType.ADVENTURE); p.getAbilities().invulnerable = true; return 0; }); } }
		}
		check("se arman saqueando", armed >= 7, armed); check("sin tirones", most < 30000, most / 1000.0 + " ms");
		// Un compañero derribado y reanimado
		var ana = server(p -> com.armas.test.Bots.join(p.level().getServer(), "Ana")); pause(10);
		check("quien llega tarde mira", server(p -> ana.isSpectator()), "");
		server(p -> { p.setGameMode(GameType.ADVENTURE); p.getAbilities().invulnerable = false; return 0; });
		if (r.state().equals("PLAY")) {
			int left = server(p -> { int n = 0; for (var b : List.copyOf(Bots.all())) if (b.isAlive() && !b.isSpectator()) { b.kill(b.level()); n++; } return n; }); pause(20);
			check("sin rivales, victoria del grupo", !r.state().equals("PLAY") && ctx.computeOnClient(mc -> GunClient.summaryShown()), r.state() + " tras " + left); shot("82_victoria");
		} else check("la partida ha acabado antes de tiempo", false, r.state());
	}

	private void prop() {
		PropHunt g = (PropHunt) Game.current(); ctx.waitFor(mc -> Bots.count() == 6, 400);
		check("entran bots", Bots.count() == 6, Bots.count()); check("hay objetos grandes por el mapa", g.objects().size() > 40, g.objects().size());
		var one = server(p -> Bots.all().getFirst()); server(p -> { g.force(one); return 0; }); pause(20);
		check("te toca ser presa", server(p -> !g.hunter(p)), "");
		// Copiar un objeto entero
		int k = -1; for (int i = 0; i < 5; i++) { int n = i; var at = server(p -> g.objects().stream().filter(b -> Props.match(p.level(), b) == n).findFirst().orElse(null)); if (at == null) continue;
			server(p -> { for (int d = 0; d < 16; d++) { Vec3 v = Vec3.atBottomCenterOf(at).add(Math.cos(d * Math.PI / 8) * 4, 0, Math.sin(d * Math.PI / 8) * 4); if (p.level().noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(v)) ) { p.teleportTo(v.x, v.y, v.z); break; } } return 0; }); pause(6);
			double[] a = server(p -> { Vec3 d = Vec3.atCenterOf(at).subtract(PropHunt.view(p)); return new double[] {Math.toDegrees(Math.atan2(-d.x, d.z)), -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()))}; }); look(a[0], a[1]); pause(4); ctx.getInput().pressKey(o -> o.keyUse); pause(24);
			int got = server(p -> g.look(p)); log(Props.ALL.get(n).name() + " -> " + got); shot("83_objeto_" + n); if (got < 0) k = got; }
		check("te conviertes en un objeto entero", k < 0, k);
		pause(200); check("los bots se esconden", server(p -> Bots.all().stream().filter(b -> !g.hunter(b)).filter(g::still).count()) >= 3, server(p -> Bots.all().stream().map(b -> (g.hunter(b) ? "caza" : g.still(b) ? "quieto" : "anda") + g.look(b)).toList()));
		var hid = server(p -> Bots.all().stream().filter(b -> !g.hunter(b) && g.still(b)).findFirst().orElse(null)); if (hid != null) { server(p -> { p.teleportTo(hid.getX() + 3, hid.getY(), hid.getZ() + 3); return 0; }); aim(hid.position().add(0, .5, 0)); pause(10); shot("84_bot_escondido"); }
		server(p -> { g.skip(); return 0; }); pause(10); int was = server(p -> g.points(p)); key(InputConstants.KEY_6); pause(8); check("la burla del cuerno da 8 puntos", server(p -> g.points(p)) >= was + 8, server(p -> g.points(p) - was)); shot("85_burla");
		check("los sonidos de las burlas existen", PropHunt.TAUNTS.stream().allMatch(t -> t.sound().isEmpty() || ctx.computeOnClient(mc -> mc.getSoundManager().getSoundEvent(net.minecraft.resources.Identifier.withDefaultNamespace(t.sound())) != null)), "");
		int before = server(p -> (int) Bots.all().stream().filter(g::hunter).count());
		for (int i = 0; i < 45; i++) { pause(40); if (i % 15 == 14) log(g.state() + " cazadores " + server(p -> Bots.all().stream().filter(g::hunter).count()) + " tiros " + server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[2]).sum())); }
		check("los bots cazan algo en 90 s, sin arrasar", server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[2]).sum()) > 0, before + " -> " + server(p -> Bots.all().stream().filter(g::hunter).count()) + " " + g.state());
		// Ahora cazas tú
		server(p -> { g.force(p); return 0; }); pause(20); server(p -> { g.skip(); return 0; }); pause(10);
		var prey = server(p -> Bots.all().stream().filter(b -> !g.hunter(b)).findFirst().orElseThrow()); server(p -> { p.teleportTo(prey.getX() + 5, prey.getY(), prey.getZ()); return 0; }); aim(prey.position()); pause(4); key(InputConstants.KEY_F); pause(10);
		check("el escáner señala a la presa", server(p -> g.scans(p)) == 2 && ctx.computeOnClient(mc -> GunClient.pins().stream().anyMatch(q -> q.label().equals("Presa cerca"))), server(p -> g.scans(p))); shot("86_escaner");
		int blocks = g.objects().size(); server(p -> Game.request(p, "lobby")); ctx.waitFor(mc -> Game.current() instanceof Lobby, 1200); check("al salir se recogen los objetos", g.objects().isEmpty(), blocks + " -> " + g.objects().size());
	}

	private void zombies() {
		Zombies g = (Zombies) Game.current(); ctx.waitFor(mc -> Bots.count() == 3, 400); check("tres bots de apoyo", Bots.count() == 3, Bots.count());
		server(p -> { p.getAbilities().invulnerable = true; g.openAll(); return 0; }); pause(260);
		int shots = 0; for (int i = 0; i < 12; i++) { pause(30); if (i == 6) shot("87_apoyo"); } shots = server(p -> Bots.all().stream().mapToInt(b -> com.armas.Stats.of(b)[2]).sum());
		check("disparan a los zombies", shots > 20, shots);
		server(p -> { p.getAbilities().invulnerable = false; p.setHealth(1); p.hurtServer(p.level(), p.level().damageSources().generic(), 50); return 0; }); pause(4); check("caes derribado", server(p -> g.isDown(p)), "");
		for (int i = 0; i < 14 && server(p -> g.isDown(p)); i++) pause(40); check("un bot te reanima", server(p -> !g.isDown(p) && p.isAlive() && !p.isSpectator()), server(p -> p.getHealth()));
		server(p -> { p.getAbilities().invulnerable = true; g.soon(); return 0; }); pause(60); check("sale el Titán", server(p -> g.finale()) == 1, server(p -> g.goal()));
		var t = server(p -> g.titan()); server(p -> { Vec3 v = t.position(); var c = com.armas.Nav.of(p.level()).around(v, 9).stream().max(Comparator.comparingDouble(b -> b.distToCenterSqr(v))).orElseThrow(); p.teleportTo(c.getX() + .5, c.getY(), c.getZ() + .5); return 0; }); pause(4); aim(t.getEyePosition()); pause(3); shot("88_titan");
		// Todos juntos a su lado, y el jugador también dispara
		server(p -> { p.getInventory().setItem(0, com.armas.Armas.loaded((com.armas.GunItem) com.armas.Armas.ITEMS.get("m249"))); com.armas.Inv.select(p, 0); return 0; }); float hp = server(p -> t.getHealth());
		for (int i = 0; i < 6; i++) { server(p -> { for (var b : Bots.all()) if (b.distanceTo(t) > 12) { var c = com.armas.Nav.of(p.level()).around(t.position(), 7); if (!c.isEmpty()) { Vec3 v = Vec3.atBottomCenterOf(c.get(c.size() - 1)); b.teleportTo(v.x, v.y, v.z); } } if (p.distanceTo(t) > 10) { var c = com.armas.Nav.of(p.level()).around(t.position(), 5); if (!c.isEmpty()) { Vec3 v = Vec3.atBottomCenterOf(c.getLast()); p.teleportTo(v.x, v.y, v.z); } } return 0; }); pause(3); aim(t.getEyePosition()); ctx.getInput().holdKeyFor(o -> o.keyAttack, 24); if (i % 2 == 1) shot("88_titan_" + i); }
		log("titán " + hp + " -> " + server(p -> t.getHealth()) + ", daño del jugador " + server(p -> com.armas.Stats.of(p)[com.armas.Stats.DAMAGE]));
		check("se le puede herir", server(p -> t.getHealth()) < hp - 60, server(p -> t.getHealth()));
		server(p -> { t.kill(p.level()); return 0; }); pause(8); check("se abre la salida", server(p -> g.finale()) == 2, server(p -> g.goal())); shot("89_salida");
		Vec3 e = server(p -> g.exit()); server(p -> { p.teleportTo(e.x + 9, e.y, e.z); return 0; }); aim(e.add(0, 1, 0)); pause(8); shot("89b_salida"); server(p -> { p.teleportTo(e.x, e.y, e.z); return 0; }); pause(12);
		check("salir gana la partida", server(p -> g.finale()) == 0 && ctx.computeOnClient(mc -> GunClient.summaryShown()), server(p -> g.goal() + " final " + g.finale() + " estoy " + p.position() + " modo " + p.gameMode() + " vida " + p.getHealth() + " salida " + g.exit())); shot("89c_victoria");
	}

	private void click(String key) { double[] v = ctx.computeOnClient(mc -> { var c = ((UiScreen) mc.gui.screen()).cells().stream().filter(q -> q.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("no está " + key)); double s = mc.getWindow().getGuiScale(); return new double[] {(c.x() + c.w() / 2.0) * s, (c.y() + c.h() / 2.0) * s}; }); ctx.getInput().setCursorPos(v[0], v[1]); pause(2); ctx.getInput().pressMouse(0); pause(3); }
	private void ui() {
		// Señalar con la rueda, impactos, casquillos y recarga
		server(p -> { p.getAbilities().invulnerable = true; p.setGameMode(GameType.ADVENTURE); p.getAbilities().invulnerable = true; return 0; }); look(20, 8); pause(5);
		ctx.getInput().pressKey(o -> o.keyPickItem); pause(8); check("la rueda señala", ctx.computeOnClient(mc -> !GunClient.pins().isEmpty() && GunHud.drawnPins() > 0), ctx.computeOnClient(mc -> GunClient.pins())); shot("90_senal");
		server(p -> { p.getInventory().setItem(0, com.armas.Armas.loaded((com.armas.GunItem) com.armas.Armas.ITEMS.get("m416"))); com.armas.Inv.select(p, 0); return 0; }); pause(12); look(20, 25);
		ctx.getInput().holdKeyFor(o -> o.keyAttack, 14); check("saltan casquillos y quedan agujeros", ctx.computeOnClient(mc -> Shells.cases() > 3 && Shells.holes() > 2), ctx.computeOnClient(mc -> Shells.cases() + " y " + Shells.holes())); shot("91_disparo"); pause(16); shot("91b_suelo");
		ctx.getInput().pressKey(InputConstants.KEY_R); for (int i = 0; i < 5; i++) { pause(8); shot("92_recarga_" + i); } pause(20);
		for (String id : List.of("kar98k", "s1897", "awm", "ump45", "p92")) { server(p -> { var s = com.armas.Armas.loaded((com.armas.GunItem) com.armas.Armas.ITEMS.get(id)); s.set(com.armas.Armas.AMMO, 1); p.getInventory().setItem(0, s); p.getInventory().setItem(12, new net.minecraft.world.item.ItemStack(com.armas.Armas.ITEMS.get("ammo_" + ((com.armas.GunItem) s.getItem()).stats.ammo()), 60)); return 0; }); pause(14); ctx.getInput().pressKey(InputConstants.KEY_R); pause(18); shot("93_" + id); pause(70); }
		// Panel del anfitrión
		key(InputConstants.KEY_N); pause(6); ctx.runOnClient(mc -> { if (!(mc.gui.screen() instanceof ModeScreen)) throw new AssertionError("no se abre"); }); int lv = Match.level; click("nivel:mas"); check("el panel cambia la dificultad", Match.level == (lv + 1) % 4, Match.level); shot("94_panel"); click("nivel:menos"); click("largo:mas"); click("largo:menos"); click("juntos:mas"); click("juntos:mas"); check("y vuelve", Match.level == lv && Match.together, Match.level); key(InputConstants.KEY_N); pause(4);
		// Ajustes
		key(InputConstants.KEY_ESCAPE); pause(5); shot("95_pausa"); click("pausa:opciones"); for (int i = 0; i < 3; i++) click("color:mas"); click("hud:menos"); click("hud:menos"); shot("96_ajustes"); click("ajustes:volver"); key(InputConstants.KEY_ESCAPE); pause(6); shot("97_mira_nueva");
		check("se guardan en un archivo", java.nio.file.Files.exists(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("armas-ajustes.json")), "");
		// Volver tras un corte, con Ana
		var ana = server(p -> com.armas.test.Bots.join(p.level().getServer(), "Ana")); pause(20); server(p -> { com.armas.test.Bots.loaded(ana); ana.getInventory().setItem(0, com.armas.Armas.loaded((com.armas.GunItem) com.armas.Armas.ITEMS.get("awm"))); ana.setHealth(9); ana.getAbilities().invulnerable = true; return 0; }); pause(4); Vec3 at = server(p -> ana.position());
		server(p -> { Game.gone(ana); ana.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.empty())); return 0; }); pause(20);
		var again = server(p -> com.armas.test.Bots.join(p.level().getServer(), "Ana")); pause(6);
		check("quien se cae vuelve con lo suyo", server(p -> again.getInventory().getItem(0).is(com.armas.Armas.ITEMS.get("awm")) && again.position().distanceTo(at) < 3), server(p -> again.getInventory().getItem(0) + " " + again.position() + " / " + at));
	}
}
