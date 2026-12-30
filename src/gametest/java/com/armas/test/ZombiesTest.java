package com.armas.test;

import com.armas.Armas;
import com.armas.GunItem;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import com.armas.game.Zombies;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Un jugador automático compra, abre una puerta y limpia la primera ronda. */
public class ZombiesTest implements FabricClientGameTest {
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
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.apply(s.getPlayerList().getPlayers().getFirst())); });
		ctx.waitFor(mc -> done.isDone(), 100);
		return done.join();
	}

	private void look(float yaw, float pitch) { ctx.runOnClient(mc -> { mc.player.setYRot(yaw); mc.player.setXRot(pitch); }); }

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> { mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0); if (Boolean.getBoolean("armas.frente")) org.lwjgl.sdl.SDLVideo.SDL_RaiseWindow(mc.getWindow().handle()); });
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("zombies"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		pause(60);
		Zombies game = (Zombies) Game.current();
		if ("mapas".equals(System.getProperty("armas.modo"))) { maps(game); end(); return; }
		check("empieza con 500 puntos", server(game::points) == 500, server(game::points));
		ctx.takeScreenshot("30_inicio");

		double[] wall = server(p -> game.find("arma", "mp5k"));
		server(p -> { p.teleportTo(wall[0] + wall[3] * 1.6, 64, wall[2] + wall[4] * 1.6); return 0; });
		aim(wall[0], wall[1] + .5, wall[2]); pause(12);
		ctx.takeScreenshot("31_arma_pared");
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		check("compra MP5K con clic", server(p -> p.getMainHandItem().is(Armas.ITEMS.get("mp5k")) && game.points(p) == 0), server(p -> p.getMainHandItem().getHoverName().getString() + ", " + game.points(p) + " puntos"));
		double[] door = server(p -> game.startDoor());
		server(p -> { p.teleportTo(door[0] + door[3] * 2, 64, door[2] + door[4] * 2); return 0; });
		aim(door[0], 65.5, door[2]); pause(16);
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		check("sin puntos la puerta no abre", server(p -> game.openCells().size()) == 1, server(p -> game.openCells().toString()));
		server(p -> { game.addPoints(p, 750); return 0; });
		ctx.getInput().pressKey(o -> o.keyUse); pause(16);
		check("la puerta abre y cobra", server(p -> game.openCells().size() == 2 && game.points(p) == 0), server(p -> game.openCells() + ", " + game.points(p) + " puntos"));
		ctx.takeScreenshot("32_puerta");

		server(p -> { check("en zombies se ven los nombres", p.getTeam() != null && p.getTeam().getNameTagVisibility() == net.minecraft.world.scores.Team.Visibility.ALWAYS, p.getTeam()); return 0; });
		server(p -> { p.teleportTo(game.start().x, 64, game.start().z); return 0; });
		for (int i = 0; i < 200 && server(p -> game.alive().isEmpty()); i += 5) pause(5);
		double first = server(p -> game.alive().stream().mapToDouble(z -> z.distanceTo(p)).min().orElse(-1));
		pause(70);
		double later = server(p -> game.alive().stream().mapToDouble(z -> z.distanceTo(p)).min().orElse(-1));
		check("los zombies te persiguen", later >= 0 && later < first, first + " -> " + later);
		server(p -> { p.setHealth(p.getMaxHealth()); return 0; });
		boolean shot = false;
		for (int i = 0; i < 420 && server(p -> game.round()) == 1; i++) {
			float[] aim = server(p -> {
				if (i0(p)) p.getInventory().setItem(20, new net.minecraft.world.item.ItemStack(Armas.ITEMS.get("ammo_9"), 99));
				var z = game.alive().stream().filter(p::hasLineOfSight).min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
				if (z == null) return null;
				double dx = z.getX() - p.getX(), dy = z.getEyeY() - .1 - p.getEyeY(), dz = z.getZ() - p.getZ();
				return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))};
			});
			if (aim != null) { look(aim[0], aim[1]); ctx.getInput().holdKey(o -> o.keyAttack); if (!shot) { shot = true; pause(3); ctx.takeScreenshot("33_combate"); } }
			else ctx.getInput().releaseKey(o -> o.keyAttack);
			if (i % 15 == 0) System.out.println("[ARMAS-TEST] . " + i + ": " + server(p -> "vida " + p.getHealth() + ", balas " + GunItem.ammo(p.getMainHandItem()) + ", vivos " + game.alive().size() + ", cerca " + game.alive().stream().filter(z -> z.distanceTo(p) < 4).count() + ", a la vista " + game.alive().stream().filter(p::hasLineOfSight).count()));
			pause(3);
			if (server(p -> game.alive().isEmpty()) && i > 60) { ctx.getInput().releaseKey(o -> o.keyAttack); pause(10); }
		}
		ctx.getInput().releaseKey(o -> o.keyAttack);
		check("supera la ronda 1", server(p -> game.round()) == 2, "ronda " + server(p -> game.round()) + ", vivos " + server(p -> game.alive().size()));
		check("gana puntos", server(game::points) > 400, server(game::points));

		int had = server(p -> { p.setHealth(p.getMaxHealth()); return game.points(p); });
		// Barricada: poner tablas con el panel, cobrar y no pagar de mas
		server(p -> { p.teleportTo(door[0] + door[3] * 2, 64, door[2] + door[4] * 2); return 0; }); pause(6);
		aim(door[0] - 2 * Math.abs(door[4]), 65.5, door[2] - 2 * Math.abs(door[3])); pause(12);
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		at = door; int planks = server(p -> planks(p));
		check("barricada reparada con clic", planks == 2 && server(game::points) == had + 10, planks + " tablas, " + server(game::points) + " puntos");
		for (int i = 0; i < 12; i++) { server(p -> { game.alive().forEach(z -> z.discard()); return 0; }); ctx.getInput().pressKey(o -> o.keyUse); pause(5); }
		check("la barricada se completa y no regala puntos", server(p -> planks(p)) > 2 && server(game::points) <= had + 80, server(p -> planks(p)) + " tablas, " + server(game::points) + " puntos");
		ctx.takeScreenshot("32_barricada");
		int full = server(p -> planks(p));
		server(p -> { var z = net.minecraft.world.entity.EntityTypes.HUSK.create(p.level(), net.minecraft.world.entity.EntitySpawnReason.EVENT); z.snapTo(door[0] - door[3] * 1.5, 64, door[2] - door[4] * 1.5, 0, 0); p.level().addFreshEntity(z); game.alive().add(z); return 0; });
		pause(70);
		check("los zombies arrancan tablas", server(p -> planks(p)) < full, full + " -> " + server(p -> planks(p)));

		server(p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(.5, 135, 62.5); return 0; });
		look(180, 52); pause(50); ctx.takeScreenshot("34_mapa");
		server(p -> { game.openAll(); return 0; });
		var views = server(p -> game.roomViews());
		for (var v : views.entrySet()) { server(p -> { p.teleportTo(v.getValue().x, 66.2, v.getValue().z); return 0; }); aim(game.start().x, 63, game.start().z); pause(12); ctx.takeScreenshot("35_" + v.getKey()); }
		ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_M); pause(12); ctx.takeScreenshot("36_mapa");
		check("M abre el mapa del complejo", ctx.computeOnClient(mc -> mc.gui.screen() instanceof com.armas.client.MapScreen && com.armas.client.MapView.name().equals("Complejo 9") && com.armas.client.MapView.marks().size() > 20), ctx.computeOnClient(mc -> com.armas.client.MapView.marks().size())); ctx.setScreen(() -> null);
		server(p -> { game.reroll(); return 0; }); String before = server(p -> game.layout());
		server(p -> { p.setGameMode(GameType.ADVENTURE); p.teleportTo(game.start().x, 64, game.start().z); p.kill(p.level()); return 0; });
		pause(290);
		check("al morir todos se reinicia", server(p -> game.round() <= 1 && game.points(p) == 500 && !p.isSpectator() && game.openCells().size() == 1), server(p -> "ronda " + game.round() + ", " + game.points(p) + " puntos, " + game.openCells()));
		check("al reiniciar cambia el mapa", !before.equals(server(p -> game.layout())), "");
		end();
	}

	private void end() {
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}

	/** Muchos mapas seguidos: distintos y recorribles enteros. */
	private void maps(Zombies game) {
		var seen = new java.util.HashSet<String>(); String lost = ""; long slow = 0;
		for (int i = 0; i < 16; i++) {
			long t = System.nanoTime();
			if (i > 0) server(p -> { game.reroll(); return 0; });
			slow = Math.max(slow, (System.nanoTime() - t) / 1_000_000);
			String l = server(p -> game.layout()); seen.add(l); System.out.println("[ARMAS-TEST] . mapa " + i + ": " + l);
			int k = i; lost += server(p -> { game.openAll(); return reach(p.level(), game.start(), game.centers()); }).stream().map(v -> " " + k + ":" + v).collect(java.util.stream.Collectors.joining());
		}
		check("cada partida un mapa distinto", seen.size() == 16, seen.size() + " de 16, el mas lento " + slow + " ms");
		check("se llega andando a todas las salas, puestos y salidas de zombies", lost.isEmpty(), lost);
	}

	private static double[] at;
	private void aim(double x, double y, double z) { float[] a = server(p -> { double dx = x - p.getX(), dy = y - p.getEyeY(), dz = z - p.getZ(); return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))}; }); look(a[0], a[1]); }
	private static int planks(ServerPlayer p) {
		int n = 0;
		for (var b : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.util.Mth.floor(at[0]) - 1, 64, net.minecraft.util.Mth.floor(at[2]) - 1, net.minecraft.util.Mth.floor(at[0]) + 1, 66, net.minecraft.util.Mth.floor(at[2]) + 1)) if (p.level().getBlockState(b).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)) n++;
		return n;
	}

	/** Destinos a los que no se llega andando por el mundo real, sin saltar. */
	private static List<net.minecraft.world.phys.Vec3> reach(net.minecraft.server.level.ServerLevel l, net.minecraft.world.phys.Vec3 from, List<net.minecraft.world.phys.Vec3> to) {
		var seen = new java.util.HashSet<net.minecraft.core.BlockPos>(); var todo = new java.util.ArrayDeque<net.minecraft.core.BlockPos>();
		todo.add(net.minecraft.core.BlockPos.containing(from));
		while (!todo.isEmpty()) { var p = todo.poll(); if (Math.abs(p.getX()) > 54 || Math.abs(p.getZ()) > 54 || !l.getBlockState(p).isAir() || !l.getBlockState(p.above()).isAir() || l.getBlockState(p.below()).isAir() || !seen.add(p)) continue; for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) todo.add(p.relative(d)); }
		return to.stream().filter(v -> !seen.contains(net.minecraft.core.BlockPos.containing(v))).toList();
	}
	private static boolean i0(ServerPlayer p) { return p.getInventory().getItem(20).isEmpty() && p.getMainHandItem().getItem() instanceof GunItem; }
}
