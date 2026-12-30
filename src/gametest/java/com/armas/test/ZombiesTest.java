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
		check("empieza con 500 puntos", server(game::points) == 500, server(game::points));
		ctx.takeScreenshot("30_inicio");

		server(p -> { p.teleportTo(-6.5, 64, -5.5); return 0; });
		look(90, 5); pause(12);
		ctx.takeScreenshot("31_arma_pared");
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		check("compra MP5K con clic", server(p -> p.getMainHandItem().is(Armas.ITEMS.get("mp5k")) && game.points(p) == 0), server(p -> p.getMainHandItem().getHoverName().getString() + ", " + game.points(p) + " puntos"));
		server(p -> { p.teleportTo(8.5, 64, .5); return 0; });
		look(-90, 5); pause(16);
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		check("sin puntos la puerta no abre", server(p -> game.openCells().size()) == 1, server(p -> game.openCells().toString()));
		server(p -> { game.addPoints(p, 750); return 0; });
		ctx.getInput().pressKey(o -> o.keyUse); pause(16);
		check("la puerta abre y cobra", server(p -> game.openCells().size() == 2 && game.points(p) == 0), server(p -> game.openCells() + ", " + game.points(p) + " puntos"));
		ctx.takeScreenshot("32_puerta");

		server(p -> { check("en zombies se ven los nombres", p.getTeam() != null && p.getTeam().getNameTagVisibility() == net.minecraft.world.scores.Team.Visibility.ALWAYS, p.getTeam()); return 0; });
		server(p -> { p.teleportTo(.5, 64, .5); return 0; });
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
		look(-128.7f, 2); pause(12);
		server(p -> { p.teleportTo(8.5, 64, .5); return 0; }); pause(6);
		ctx.getInput().pressKey(o -> o.keyUse); pause(8);
		int planks = server(p -> planks(p));
		check("barricada reparada con clic", planks == 2 && server(game::points) == had + 10, planks + " tablas, " + server(game::points) + " puntos");
		for (int i = 0; i < 12; i++) { ctx.getInput().pressKey(o -> o.keyUse); pause(5); }
		check("la barricada se completa y no regala puntos", server(p -> planks(p)) > 2 && server(game::points) <= had + 80, server(p -> planks(p)) + " tablas, " + server(game::points) + " puntos");
		ctx.takeScreenshot("32_barricada");
		int full = server(p -> planks(p));
		server(p -> { var z = net.minecraft.world.entity.EntityTypes.HUSK.create(p.level(), net.minecraft.world.entity.EntitySpawnReason.EVENT); z.snapTo(12.5, 64, .5, 0, 0); p.level().addFreshEntity(z); game.alive().add(z); return 0; });
		pause(70);
		check("los zombies arrancan tablas", server(p -> planks(p)) < full, full + " -> " + server(p -> planks(p)));

		server(p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(.5, 135, 62.5); return 0; });
		look(180, 52); pause(50); ctx.takeScreenshot("34_mapa");
		int[][] rooms = {{-42, -42}, {-21, -42}, {0, -21}, {21, -21}, {-42, 21}, {21, 42}};
		for (int[] r : rooms) { server(p -> { p.teleportTo(r[0] - 7.5, 67.5, r[1] + 8.5); return 0; }); look(-140, 15); pause(14); ctx.takeScreenshot("35_zona_" + r[0] + "_" + r[1]); }

		server(p -> { p.setGameMode(GameType.ADVENTURE); p.teleportTo(.5, 64, .5); p.kill(p.level()); return 0; });
		pause(230);
		check("al morir todos se reinicia", server(p -> game.round() <= 1 && game.points(p) == 500 && !p.isSpectator() && game.openCells().size() == 1), server(p -> "ronda " + game.round() + ", " + game.points(p) + " puntos, " + game.openCells()));
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}

	private static int planks(ServerPlayer p) {
		int n = 0;
		for (var b : net.minecraft.core.BlockPos.betweenClosed(11, 64, -4, 11, 66, 4)) if (p.level().getBlockState(b).is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)) n++;
		return n;
	}

	private static boolean i0(ServerPlayer p) { return p.getInventory().getItem(20).isEmpty() && p.getMainHandItem().getItem() instanceof GunItem; }
}
