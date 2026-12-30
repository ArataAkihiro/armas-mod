package com.armas.test;

import com.armas.client.MenuScreen;
import com.armas.game.Game;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Fotos limpias de los mapas para los fondos y tarjetas de los menús. */
final class PhotoTest {
	static void run(ClientGameTestContext ctx) {
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0));
		ctx.takeScreenshot("00_menu");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(mc.gui.screen(), mc.options)));
		ctx.waitTicks(5); ctx.takeScreenshot("00_opciones");
		ctx.runOnClient(mc -> mc.gui.setScreen(new MenuScreen()));
		String[] modes = {"lobby", "ffa", "zombies", "royale"};
		double[][][] at = {{{0.5, 67, 12.5, 180, 8}}, {{-6.5, 72, 30.5, 200, 18}, {9.5, 66, 12.5, 150, 2}}, {{-3.5, 67, 17.5, 195, 10}, {-34.5, 68, -33.5, 135, 14}}, {{34.5, 92, 46.5, 145, 14}, {-62.5, 88, 52.5, 145, 16}}};
		for (int i = 0; i < modes.length; i++) {
			String mode = modes[i];
			if (i == 0) {
				ctx.runOnClient(mc -> new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("lobby"));
				ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
			} else {
				Game old = Game.current();
				server(ctx, p -> Game.request(p, mode));
				ctx.waitFor(mc -> Game.current() != old && mc.gui.screen() == null, 1200);
			}
			ctx.waitTicks(30);
			for (int j = 0; j < at[i].length; j++) {
				double[] v = at[i][j];
				server(ctx, p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(p.level(), v[0], v[1], v[2], java.util.Set.of(), (float) v[3], (float) v[4], true); });
				ctx.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
				ctx.waitTicks(70);
				ctx.takeScreenshot(TestScreenshotOptions.of("foto_" + mode + j).disableCounterPrefix().withSize(1280, 720));
			}
		}
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin")));
		ctx.waitTicks(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
	}
	private static void server(ClientGameTestContext ctx, Consumer<ServerPlayer> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.accept(s.getPlayerList().getPlayers().getFirst())); });
		ctx.waitFor(mc -> done.isDone(), 200); done.join();
	}
}
