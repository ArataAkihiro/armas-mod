package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.client.GunClient;
import com.armas.client.KeyGuide;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import com.armas.game.Ffa;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Duelo por equipos, rachas, cámara de la baja, tumbarse, deslizarse y votación, con jugadores de mentira. */
public class DuelTest implements FabricClientGameTest {
	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext ctx;

	private void check(String name, boolean ok, Object got) {
		System.out.println("[ARMAS-TEST] " + (ok ? "OK    " : "FALLO ") + name + " -> " + got);
		if (!ok) failures.add(name + " -> " + got);
	}

	private void pause(int ticks) {
		for (int i = 0; i < ticks; i++) {
			long start = System.nanoTime();
			ctx.waitTick();
			long left = 50 - (System.nanoTime() - start) / 1_000_000;
			if (Boolean.getBoolean("armas.watch") && left > 0) try { Thread.sleep(left); } catch (InterruptedException e) { throw new RuntimeException(e); }
		}
	}

	private <T> T server(Function<ServerPlayer, T> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.apply(s.getPlayerList().getPlayers().stream().filter(o -> s.isSingleplayerOwner(o.nameAndId())).findFirst().orElseThrow())); });
		ctx.waitFor(mc -> done.isDone(), 100);
		return done.join();
	}

	private void look(float yaw, float pitch) { ctx.runOnClient(mc -> { mc.player.setYRot(yaw); mc.player.setXRot(pitch); }); }

	private static final int Z = com.mojang.blaze3d.platform.InputConstants.KEY_Z;
	private void hit(ServerPlayer victim, ServerPlayer by, float n) { server(p -> { victim.hurtServer(p.level(), p.level().damageSources().playerAttack(by), n); return 0; }); }

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context; var in = ctx.getInput();
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0));
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("duel"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		pause(40);
		Ffa game = (Ffa) Game.current();
		var ana = server(p -> Bots.join(p.level().getServer(), "Ana")); var beto = server(p -> Bots.join(p.level().getServer(), "Beto")); pause(10);
		check("equipos equilibrados", server(p -> game.side(p) == 0 && game.side(ana) == 1 && game.side(beto) == 0), server(p -> game.side(p) + " " + game.side(ana) + " " + game.side(beto)));
		check("cada equipo en su lado", server(p -> game.home(p, p.position()) && game.home(ana, ana.position()) && game.home(beto, beto.position()) && p.getZ() * ana.getZ() < 0), server(p -> p.getZ() + " / " + ana.getZ()));
		check("solo ves el nombre de los tuyos", server(p -> p.getTeam() == beto.getTeam() && p.getTeam() != ana.getTeam() && p.getTeam().getNameTagVisibility() == net.minecraft.world.scores.Team.Visibility.HIDE_FOR_OTHER_TEAMS), "");
		server(p -> { Bots.loaded(ana); Bots.loaded(beto); return 0; }); pause(45); ctx.takeScreenshot("60_duelo");
		hit(beto, server(p -> p), 6); hit(ana, server(p -> p), 6); pause(2);
		check("sin fuego amigo", server(p -> beto.getHealth() == 20 && ana.getHealth() < 20), server(p -> beto.getHealth() + " " + ana.getHealth()));

		// Tumbarse y deslizarse
		in.pressKey(Z); pause(6); check("Z te tumba", server(p -> p.getPose()) == net.minecraft.world.entity.Pose.SWIMMING, server(p -> p.getPose())); ctx.takeScreenshot("61_tumbado");
		in.pressKey(Z); pause(6); check("Z te levanta", server(p -> p.getPose()) == net.minecraft.world.entity.Pose.STANDING, server(p -> p.getPose()));
		float yaw = server(p -> { float best = 0; double far = 0; Vec3 where = p.position();
			for (int i = 0; i < 60; i++) { Vec3 s = game.spawnPoint(List.of()); for (int a = 0; a < 360; a += 45) { Vec3 v = Vec3.directionFromRotation(0, a), e = s.add(0, .4, 0); double d = 99; for (int w = -1; w < 2; w++) { Vec3 o = e.add(new Vec3(-v.z, 0, v.x).scale(w * .45)); d = Math.min(d, p.level().clip(new net.minecraft.world.level.ClipContext(o, o.add(v.scale(14)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getLocation().distanceTo(o)); } if (d > far) { far = d; best = a; where = s; } } }
			p.teleportTo(where.x, where.y, where.z); System.out.println("[ARMAS-TEST] . despejado " + far); return best; });
		look(yaw, 0); pause(6); Vec3 spot = server(p -> p.position());
		in.holdKey(o -> o.keyUp); in.holdKey(o -> o.keySprint); pause(8); Vec3 a0 = server(p -> p.position());
		System.out.println("[ARMAS-TEST] . corre " + ctx.computeOnClient(mc -> mc.player.isSprinting() + " suelo " + mc.player.onGround() + " v " + mc.player.getDeltaMovement() + " comida " + mc.player.getFoodData().getFoodLevel() + " avance " + mc.player.zza + " choque " + mc.player.horizontalCollision + " usa " + mc.player.isUsingItem() + " tecla " + mc.options.keySprint.isDown() + mc.options.keyUp.isDown() + " pose " + mc.player.getPose()) + " movido " + server(p -> p.position().distanceTo(spot)));
		in.holdKey(o -> o.keyShift); pause(3); var pose = server(p -> p.getPose()); ctx.takeScreenshot("62_deslizar"); pause(6); double far = server(p -> p.position().distanceTo(a0));
		in.releaseKey(o -> o.keyShift); in.releaseKey(o -> o.keyUp); in.releaseKey(o -> o.keySprint); pause(12);
		check("agacharse corriendo desliza", pose == net.minecraft.world.entity.Pose.SWIMMING && far > 2, pose + ", " + far + " m");
		check("y acaba en pie", server(p -> p.getPose()) == net.minecraft.world.entity.Pose.STANDING, server(p -> p.getPose()));

		// Rachas
		server(p -> { p.teleportTo(spot.x, spot.y, spot.z); Vec3 d = Vec3.directionFromRotation(0, yaw).scale(7); ana.setHealth(20); ana.snapTo(spot.x + d.x, spot.y, spot.z + d.z, 0, 0); beto.snapTo(spot.x, spot.y, spot.z, 0, 0); return 0; }); look(yaw, 8); pause(5);
		server(p -> { game.streak(p, 3); return 0; }); pause(14);
		check("el radar marca al rival y no al compañero", ctx.computeOnClient(mc -> com.armas.client.MapView.marks().stream().filter(k -> k.kind() == com.armas.Net.ENEMY).count()) == 1, ""); ctx.takeScreenshot("63_radar");
		server(p -> { game.streak(p, 5); return 0; }); pause(30); check("el suministro protege", server(p -> p.getArmorValue()) > 8, server(p -> p.getArmorValue()));
		server(p -> { game.streak(p, 7); return 0; }); pause(3); ctx.takeScreenshot("64_torreta"); pause(27);
		check("la torreta dispara al rival y respeta al compañero", server(p -> (ana.getHealth() < 20 || !ana.isAlive()) && beto.getHealth() == 20 && p.getHealth() == 20), server(p -> ana.getHealth() + " " + beto.getHealth()));

		// Marcador y cámara
		int had = server(p -> game.score(0)); boolean alive = server(p -> ana.isAlive()); if (alive) hit(ana, server(p -> p), 500); pause(3);
		check("la baja suma al equipo", server(p -> game.score(0)) == had + (alive ? 1 : 0) && server(p -> game.score(0)) >= 1, server(p -> game.score(0) + " - " + game.score(1)));
		pause(45); hit(server(p -> p), beto, 500); check("tu compañero no te mata", server(p -> p.isAlive()), "");
		server(p -> { List<net.minecraft.world.entity.Entity> l = new ArrayList<>(); p.level().getAllEntities().forEach(q -> { if (q instanceof net.minecraft.world.entity.animal.golem.CopperGolem) l.add(q); }); l.forEach(q -> q.discard()); return 0; });
		var eva = server(p -> Bots.join(p.level().getServer(), "Eva")); pause(10); server(p -> { Bots.loaded(eva); Vec3 d = Vec3.directionFromRotation(0, yaw).scale(6); eva.snapTo(spot.x + d.x, spot.y, spot.z + d.z, yaw + 180, 0); return 0; }); int eside = server(p -> game.side(eva));
		pause(30); hit(server(p -> p), eva, 500); pause(20);
		check("cámara de quien te elimina", eside == 1 && server(p -> p.isSpectator() && p.getCamera() == eva), eside + " " + server(p -> p.getCamera().getScoreboardName())); ctx.takeScreenshot("65_camara");
		pause(55); check("y vuelves a tu lado armado", server(p -> !p.isSpectator() && p.getCamera() == p && game.home(p, p.position()) && p.getMainHandItem().getItem() instanceof GunItem), server(p -> p.position()));

		// Votación
		server(p -> { game.finish("el equipo rojo"); return 0; }); ctx.waitFor(mc -> GunClient.vote().options().size() == 3, 600); pause(8);
		in.pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_2); pause(6);
		var vote = ctx.computeOnClient(mc -> GunClient.vote());
		check("se vota con los números", vote.options().size() == 3 && vote.mine() == 1 && vote.counts().get(1) == 1 && vote.options().getFirst().equals("duel"), vote); ctx.takeScreenshot("66_votacion");
		ctx.waitFor(mc -> Game.current() != game, 1200); pause(40);
		check("se juega lo votado", Game.mode().equals(vote.options().get(1)), Game.mode()); check("se cierra la votación", ctx.computeOnClient(mc -> GunClient.vote()).options().isEmpty(), ""); ctx.takeScreenshot("67_siguiente");
		end();
	}

	private void end() {
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}

}
