package com.armas.test;

import com.armas.Armas;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import com.armas.game.Royale;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Una partida entera de battle royale con un jugador automático. */
public class RoyaleTest implements FabricClientGameTest {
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
		long t0 = System.nanoTime();
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("royale"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 2400);
		System.out.println("[ARMAS-TEST] carga de la isla: " + (System.nanoTime() - t0) / 1_000_000 + " ms");
		pause(40);
		Royale game = (Royale) Game.current();
		server(p -> { check("nombres ocultos", p.getTeam() != null && p.getTeam().getNameTagVisibility() == net.minecraft.world.scores.Team.Visibility.NEVER, p.getTeam()); return 0; });
		server(p -> { p.teleportTo(.5, 220, -2.5); return 0; });
		look(180, 20); pause(10); ctx.takeScreenshot("40_sala");
		ctx.getInput().pressKey(o -> o.keyUse); pause(6);
		check("el bloque verde inicia la cuenta", server(p -> game.state()).equals("COUNTDOWN"), server(p -> game.state()));
		server(p -> { game.skip(); return 0; }); pause(12);
		pause(20); ctx.getInput().holdKeyFor(o -> o.keyJump, 3); pause(8);
		check("salta planeando", server(p -> game.state().equals("PLAY") && p.isFallFlying() && p.getY() > 180), server(p -> game.state() + ", y=" + p.getY() + ", planea=" + p.isFallFlying()));
		check("cajas repartidas", server(p -> game.crates().size()) > 60, server(p -> game.crates().size()));
		double[] a = server(p -> new double[] {p.getX(), p.getY(), p.getZ()});
		pause(50); ctx.takeScreenshot("41_planeo");
		double[] b = server(p -> new double[] {p.getX(), p.getY(), p.getZ()});
		double run = Math.hypot(b[0] - a[0], b[2] - a[2]);
		check("avanza al planear", run > 25 && server(p -> p.isFallFlying()), Math.round(run) + " m, baja " + Math.round(a[1] - b[1]));

		// Aterrizar en el hospital, junto a una caja
		var box = server(p -> game.crates().stream().filter(c -> Math.abs(c.getX() + 98) < 30 && Math.abs(c.getZ() - 12) < 30 && p.level().getBlockState(c.offset(-1, 0, 0)).isAir() && p.level().getBlockState(c.offset(-2, 0, 0)).isAir() && !p.level().getBlockState(c.offset(-2, -1, 0)).isAir()).findFirst().orElseThrow());
		server(p -> { p.stopFallFlying(); p.setDeltaMovement(0, 0, 0); p.teleportTo(box.getX() - 1.5, box.getY(), box.getZ() + .5); return 0; });
		look(-90, 35); pause(25);
		check("al aterrizar pierde el planeador", server(p -> p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty()), "");
		check("aterriza sin dano", server(p -> p.getHealth()) == 20, server(p -> p.getHealth()));
		float[] aim = server(p -> { double dx = box.getX() + .5 - p.getX(), dy = box.getY() + .5 - p.getEyeY(), dz = box.getZ() + .5 - p.getZ(); return new float[] {(float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))}; });
		look(aim[0], aim[1]); pause(6);
		ctx.takeScreenshot("42_caja");
		ctx.getInput().pressKey(o -> o.keyUse); pause(12);
		server(p -> { p.teleportTo(box.getX() + .5, box.getY(), box.getZ() + .5); return 0; }); pause(30);
		check("la caja suelta botin y se recoge", server(p -> !game.crates().contains(box) && !p.getInventory().isEmpty()), server(p -> { var l = new ArrayList<String>(); for (int i = 0; i < 36; i++) if (!p.getInventory().getItem(i).isEmpty()) l.add(p.getInventory().getItem(i).toString()); return l; }));
		pause(30);
		check("zombies en el hospital", server(p -> game.zombies()) > 5, server(p -> game.zombies()));

		// Escaleras: hueco para la cabeza en todos los tramos, y subida andando en el edificio más alto
		var bad = server(p -> { var l = new ArrayList<String>(); for (var f : game.flights()) for (int k = -10; k <= 90; k++) {
			double t = k * .05, edge = Math.min(3.99, t + .3), feet = edge < 0 ? 0 : (int) edge + (edge % 1 < .5 ? .5 : 1);
			if (!p.level().noCollision(new net.minecraft.world.phys.AABB(f.getX() + .7, f.getY() + feet + .01, f.getZ() + t - .3, f.getX() + 1.3, f.getY() + feet + 1.8, f.getZ() + t + .3))) { l.add(f.toShortString() + " a " + t); break; } }
			return l; });
		check("se cabe por todas las escaleras", bad.isEmpty() && server(p -> game.flights().size()) > 40, server(p -> game.flights().size()) + " tramos, mal: " + bad);
		var tall = server(p -> { var top = game.flights().stream().max(java.util.Comparator.comparingInt(f -> f.getY())).orElseThrow(); return game.flights().stream().filter(f -> f.getZ() == top.getZ() && Math.abs(f.getX() - top.getX()) <= 2).toList(); });
		for (var f : tall) {
			server(p -> { p.setHealth(20); p.teleportTo(f.getX() + 1, f.getY(), f.getZ() - .5); return 0; }); look(0, 10); pause(4);
			ctx.getInput().holdKey(o -> o.keyUp); pause(26); ctx.getInput().releaseKey(o -> o.keyUp); pause(4);
			check("sube andando el tramo a " + f.toShortString(), server(p -> Math.abs(p.getY() - f.getY() - 4)) < .1, server(p -> p.getY() - f.getY()));
		}
		ctx.takeScreenshot("42_azotea");

		// Curarse manteniendo clic derecho
		server(p -> { p.setGameMode(GameType.ADVENTURE); p.teleportTo(-30.5, 200, 60.5); p.level().setBlock(new net.minecraft.core.BlockPos(-31, 199, 60), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3); p.setHealth(8); p.getInventory().clearContent(); p.getInventory().setSelectedSlot(3); p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(3)); p.getInventory().setItem(3, new net.minecraft.world.item.ItemStack(Armas.ITEMS.get("venda"), 2)); return 0; });
		look(0, -40); pause(14);
		float before = server(p -> p.getHealth());
		ctx.getInput().holdKey(o -> o.keyUse); pause(56); ctx.getInput().releaseKey(o -> o.keyUse); pause(4);
		check("la venda cura y sin ella no hay regeneracion", before == 8 && server(p -> p.getHealth()) == 13, before + " -> " + server(p -> p.getHealth()));

		// Mapa grande
		ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_M); pause(6); ctx.takeScreenshot("42_mapa");
		check("M abre el mapa de la isla", ctx.computeOnClient(mc -> mc.gui.screen() instanceof com.armas.client.MapScreen && com.armas.client.MapView.name().equals("La isla") && com.armas.client.MapView.drawn() > .95 && com.armas.client.MapView.marks().size() >= 9), ctx.computeOnClient(mc -> com.armas.client.MapView.name() + " " + com.armas.client.MapView.drawn() + " " + com.armas.client.MapView.marks().size()));
		ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_M); pause(4);
		check("M lo cierra", ctx.computeOnClient(mc -> mc.gui.screen() == null), "");
		// Zona y suministros
		server(p -> { game.skip(); return 0; }); pause(10);
		check("la zona se cierra", server(p -> game.closing() && p.level().getWorldBorder().getSize() < 460), server(p -> p.level().getWorldBorder().getSize()));
		check("cae un suministro", server(p -> game.drops().size()) == 1, server(p -> game.drops().toString()));
		var drop = server(p -> game.drops().getFirst());
		server(p -> { p.teleportTo(drop.getX() - 9.5, drop.getY() + 5, drop.getZ() + .5); p.setGameMode(GameType.SPECTATOR); return 0; });
		look(-90, 20); pause(40); ctx.takeScreenshot("43_suministro");
		for (int i = 0; i < 9; i++) { server(p -> { game.skip(); return 0; }); pause(3); }
		check("llega a la zona final", server(p -> game.phase()) == 5, server(p -> game.phase()));
		server(p -> { p.setGameMode(GameType.ADVENTURE); p.setHealth(20); p.teleportTo(-30.5, 200, 60.5); p.level().getWorldBorder().setCenter(100, 100); p.level().getWorldBorder().setSize(6); return 0; });
		pause(45);
		check("fuera de la zona quema 5 por segundo al final", server(p -> p.getHealth() <= 10 && p.getHealth() > 0), server(p -> p.getHealth() + " " + game.state()));

		// Vistas del mapa y reinicio
		server(p -> { if (p.isAlive() && game.state().equals("PLAY")) p.kill(p.level()); return 0; }); pause(30);
		check("al caer termina", server(p -> game.state()).equals("END"), server(p -> game.state()));
		server(p -> { p.setGameMode(GameType.SPECTATOR); p.level().getWorldBorder().setSize(2000); return 0; });
		server(p -> { game.skip(); return 0; }); pause(20);
		check("vuelve a la sala", server(p -> game.state().equals("LOBBY") && !p.isSpectator() && p.getY() > 215), server(p -> game.state() + " y=" + p.getY()));
		server(p -> { p.setGameMode(GameType.SPECTATOR); return 0; });
		int[][] views = {{0, 150, 150, 32}, {0, 105, 62, 35}, {88, 100, -22, 32}, {-98, 95, 62, 28}, {100, 95, 70, 30}, {88, 95, 140, 28}, {-5, 90, -45, 28}};
		String[] n = {"isla", "ciudad", "base", "hospital", "puerto", "central", "pueblo"};
		for (int i = 0; i < n.length; i++) { int[] v = views[i]; server(p -> { p.teleportTo(v[0] + .5, v[1], v[2] + .5); return 0; }); look(180, v[3]); pause(i == 0 ? 60 : 22); ctx.takeScreenshot("44_" + n[i]); }
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}
}
