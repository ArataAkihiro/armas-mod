package com.armas.test;

import com.armas.client.MenuScreen;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Lo común a las pruebas nuevas. */
abstract class Probe {
	final List<String> failures = new ArrayList<>();
	ClientGameTestContext ctx;
	void check(String name, boolean ok, Object got) { System.out.println("[ARMAS-TEST] " + (ok ? "OK    " : "FALLO ") + name + " -> " + got); if (!ok) failures.add(name + " -> " + got); }
	<T> T server(Function<ServerPlayer, T> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.apply(s.getPlayerList().getPlayers().stream().filter(o -> s.isSingleplayerOwner(o.nameAndId())).findFirst().orElseThrow())); });
		ctx.waitFor(mc -> done.isDone(), 400);
		return done.join();
	}
	void look(double yaw, double pitch) { ctx.runOnClient(mc -> { mc.player.setYRot((float) yaw); mc.player.setXRot((float) pitch); }); }
	void pause(int n) { ctx.waitTicks(n); }
	void shot(String name) { ctx.takeScreenshot(name); }
	/** Foto limpia, sin marcadores, para las tarjetas del menú. */
	void card(String name) { ctx.runOnClient(mc -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); }); pause(3); ctx.takeScreenshot(net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions.of(name).disableCounterPrefix().withSize(1280, 720)); ctx.runOnClient(mc -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); }); }
	void key(int k) { ctx.getInput().pressKey(k); }
	abstract void play();
	void run(ClientGameTestContext c, String mode) {
		ctx = c; ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> { mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0); new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play(mode); });
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 2400);
		pause(40);
		try { play(); } catch (RuntimeException | AssertionError e) { try { shot("99_error"); } catch (RuntimeException x) { /* ya se informa del primero */ } throw e; }
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin"))); pause(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}
}
