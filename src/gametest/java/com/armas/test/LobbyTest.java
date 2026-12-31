package com.armas.test;

import com.armas.Armas;
import com.armas.client.MenuScreen;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Pasa por todos los modos desde el lobby sin salir de la partida. */
public class LobbyTest implements FabricClientGameTest {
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

	private void go(String mode) {
		ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_N); pause(6);
		boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof com.armas.client.ModeScreen);
		check("N abre el menu de modos", open, mode);
		if (!open) return;
		if (mode.equals("ffa")) ctx.takeScreenshot("51_modos");
		var c = ctx.computeOnClient(mc -> ((com.armas.client.UiScreen) mc.gui.screen()).cells().stream().filter(q -> q.key().equals("modo:" + mode)).findFirst().orElseThrow());
		double k = ctx.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		Game old = Game.current();
		long t = System.nanoTime();
		ctx.getInput().setCursorPos((c.x() + 20) * k, (c.y() + 10) * k); pause(2);
		ctx.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		arrive(old);
		System.out.println("[ARMAS-TEST] cambio a " + mode + ": " + (System.nanoTime() - t) / 1_000_000 + " ms");
		pause(25);
	}
	/** Mayor vaivén al andar y mayor retraso del arma al girar. */
	private float[] steady(boolean aiming, String shot) {
		server(p -> { p.teleportTo(-12.5, 64, 6.5); return 0; }); look(-90, 0); pause(5);
		if (aiming) { ctx.getInput().holdKey(o -> o.keyUse); pause(10); }
		ctx.getInput().holdKey(o -> o.keyUp); pause(6);
		float bob = 0, lag = 0;
		for (int i = 0; i < 16; i++) {
			int k = i;
			ctx.runOnClient(mc -> mc.player.setYRot(-90 + (k % 2 == 0 ? 6 : -6)));
			pause(1);
			float[] now = ctx.computeOnClient(mc -> {
				var s = new net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState();
				mc.player.firstPersonHandsAndItems().extractRenderState(mc.player, 1, s);
				return new float[] {mc.player.avatarState().getInterpolatedBob(1), Math.abs(s.viewYRot - s.yBob)};
			});
			bob = Math.max(bob, now[0]); lag = Math.max(lag, now[1]);
		}
		ctx.takeScreenshot(shot);
		ctx.getInput().releaseKey(o -> o.keyUp); if (aiming) ctx.getInput().releaseKey(o -> o.keyUse); pause(8);
		return new float[] {bob, lag};
	}
	private void arrive(Game old) { ctx.waitFor(mc -> Game.current() != old && mc.gui.screen() == null && mc.player != null && mc.level != null && mc.level.dimension() == mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst().level().dimension(), 1200); }
	private String where() { return server(p -> Game.current().getClass().getSimpleName() + " en " + p.level().dimension().identifier() + " y=" + Math.round(p.getY()) + " " + p.getMainHandItem().getHoverName().getString()); }

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> { mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0); if (Boolean.getBoolean("armas.frente")) org.lwjgl.sdl.SDLVideo.SDL_RaiseWindow(mc.getWindow().handle()); });
		ctx.takeScreenshot("49_menu");
		ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("lobby"));
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		pause(70);
		check("empieza en el lobby armado", where().startsWith("Lobby") && where().endsWith("M416"), where());
		check("dianas", server(p -> ((com.armas.game.Lobby) Game.current()).targets().stream().filter(h -> h != null && h.isAlive()).count()) == 9, "");
		int port = ctx.computeOnClient(mc -> mc.getSingleplayerServer().getPort());
		look(180, 4); pause(6); ctx.takeScreenshot("50_lobby"); look(0, 0); pause(6); ctx.takeScreenshot("50_lobby_fondo");
		check("un invitado no puede cambiar de modo", server(p -> !Game.request(net.fabricmc.fabric.api.entity.FakePlayer.get(p.level(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Invitado")), "ffa")), "");
		check("un modo inventado se rechaza", server(p -> !Game.request(p, "nada")), "");
		// Balanceo: andando y girando a la vez, sin apuntar y apuntando
		float[] hip = steady(false, "53_cadera"), aim = steady(true, "54_apuntando");
		check("sin apuntar se balancea", hip[0] > .02 && hip[1] > .5, hip[0] + " / " + hip[1]);
		check("apuntando no se balancea", aim[0] < 1e-4 && aim[1] < 1e-3, aim[0] + " / " + aim[1]);
		server(p -> { Game.current().choose(p, new com.armas.Net.Loadout("awm", "deagle")); return 0; }); pause(4);
		check("elegir arma en el lobby", where().endsWith("AWM"), where());

		go("ffa");
		check("todos contra todos con el arma elegida", where().startsWith("Ffa en armas:ffa") && where().endsWith("AWM"), where());
		server(p -> { p.kill(p.level()); return 0; }); pause(30);
		check("reaparece en el mismo modo", where().startsWith("Ffa en armas:ffa"), where());
		go("race");
		check("carrera de armas", where().startsWith("Ffa en armas:ffa") && where().endsWith("P92"), where());
		go("zombies");
		check("zombies", where().startsWith("Zombies en armas:zombies") && where().endsWith("P1911"), where());
		server(p -> { p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40); return 0; });
		ctx.takeScreenshot("52_zombies");
		go("royale");
		check("battle royale con cuenta atras", where().startsWith("Royale en armas:royale") && server(p -> ((com.armas.game.Royale) Game.current()).state()).equals("COUNTDOWN"), where());
		check("no arrastra ventajas ni objetos", server(p -> p.getMaxHealth() == 20 && p.getInventory().isEmpty()), server(p -> p.getMaxHealth()));
		var royale = (com.armas.game.Royale) Game.current();
		server(p -> { royale.skip(); return 0; }); pause(35); ctx.getInput().holdKeyFor(o -> o.keyJump, 3); pause(8);
		check("salta", server(p -> p.isFallFlying() && royale.state().equals("PLAY")), where());
		server(p -> { p.stopFallFlying(); p.setDeltaMovement(0, 0, 0); p.teleportTo(3.5, 70, .5); return 0; }); pause(50); // planeando es invulnerable
		server(p -> { p.kill(p.level()); return 0; }); pause(25);
		check("la partida termina", server(p -> royale.state()).equals("END"), server(p -> royale.state()));
		server(p -> { royale.skip(); return 0; });
		arrive(royale); pause(40);
		check("al acabar vuelve solo al lobby", where().startsWith("Lobby en minecraft:overworld"), where());
		go("zombies");
		check("volver a un modo ya visitado", where().startsWith("Zombies en armas:zombies"), where());
		check("armas de la pared sin duplicar", server(p -> { int[] n = {0}; p.level().getAllEntities().forEach(e -> { if (e instanceof net.minecraft.world.entity.decoration.ItemFrame) n[0]++; }); return n[0]; }) <= 45, "");
		check("la conexion no se ha cerrado", ctx.computeOnClient(mc -> mc.getSingleplayerServer().isPublished() && mc.getSingleplayerServer().getPort() == port), port);
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}
}
