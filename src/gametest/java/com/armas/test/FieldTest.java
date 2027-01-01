package com.armas.test;

import com.armas.client.MenuScreen;
import com.armas.game.Ffa;
import com.armas.game.Field;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/** Los mapas de tiroteo: se llega a todo andando, hay sitio para los dos equipos y rotan solos. */
final class FieldTest {
	private final List<String> failures = new ArrayList<>();
	private ClientGameTestContext ctx;
	private void check(String name, boolean ok, Object got) { System.out.println("[ARMAS-TEST] " + (ok ? "OK    " : "FALLO ") + name + " -> " + got); if (!ok) failures.add(name + " -> " + got); }
	private <T> T server(Function<ServerPlayer, T> run) {
		var done = ctx.computeOnClient(mc -> { var s = mc.getSingleplayerServer(); return s.submit(() -> run.apply(s.getPlayerList().getPlayers().getFirst())); });
		ctx.waitFor(mc -> done.isDone(), 400);
		return done.join();
	}
	private final int from;
	FieldTest(int from) { this.from = from; }
	void run(ClientGameTestContext c) {
		ctx = c;
		ctx.waitForScreen(MenuScreen.class);
		ctx.runOnClient(mc -> { mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0); Ffa.wanted = Field.IDS.get(from + 1); new MenuScreen() {{ init(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()); }}.play("ffa"); });
		ctx.waitFor(mc -> mc.player != null && mc.level != null && Game.active() && mc.gui.screen() == null, 1200);
		int[][][] views = {{{0, 7, -30, 200, 15}, {-38, 8, -40, 300, 20}, {42, 8, 10, 160, 15}}, {{0, 34, -58, 0, 35}, {-41, 12, 34, 200, 20}, {-10, 2, -58, 0, 0}}, {{0, 32, -58, 0, 30}, {-30, 8, -46, 330, 15}, {0, 14, 30, 180, 15}}, {{0, 11, -55, 0, 15}, {30, 2, -20, 90, 10}, {0, 9, 0, 0, 20}}, {{0, 10, -50, 0, 15}, {-30, 2, -20, 270, 10}, {0, 9, 20, 180, 20}}};
		for (int i = from; i < (from == 0 ? 3 : 5); i++) {
			String id = Field.IDS.get(i + 1);
			if (i > from) { Game old = Game.current(); server(p -> Game.request(p, "ffa@" + id)); ctx.waitFor(mc -> Game.current() != old, 1200); }
			ctx.waitTicks(40);
			Ffa g = (Ffa) Game.current(); Field f = g.field();
			check(id + ": es el mapa pedido", f.id.equals(id), f.id);
			check(id + ": puntos de aparicion", f.spawns.size() > 500, f.spawns.size());
			long a = f.spawns.stream().filter(v -> v.z < -f.halfZ / 3.0).count(), b = f.spawns.stream().filter(v -> v.z > f.halfZ / 3.0).count();
			check(id + ": sitio para los dos equipos", a > 120 && b > 120 && Math.min(a, b) * 100 / Math.max(a, b) > 75, a + " y " + b);
			var bad = f.musts.stream().filter(m -> !f.reachable(m)).toList();
			check(id + ": se sube a todos los sitios altos", bad.isEmpty() && f.musts.size() >= 3, f.musts.size() + ", mal: " + bad);
			check(id + ": apareces dentro", server(p -> Math.abs(p.getX() - f.cx) < f.halfX && Math.abs(p.getZ()) < f.halfZ && p.getY() >= 63.9 && !p.isInWall()), server(p -> p.position()));
			check(id + ": objetos por el suelo", server(p -> g.items()) >= 40, server(p -> g.items()));
			ctx.takeScreenshot("70_" + id + "_dentro");
			for (int j = 0; j < 3; j++) { int[] v = views[i][j]; server(p -> { p.setGameMode(GameType.SPECTATOR); p.teleportTo(p.level(), f.cx + v[0] + .5, 64 + v[1], v[2] + .5, java.util.Set.of(), v[3], v[4], true); return 0; }); ctx.waitTicks(50); ctx.takeScreenshot("71_" + id + j); }
			ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_M); ctx.waitTicks(6); ctx.takeScreenshot("72_" + id + "_mapa"); ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_M); ctx.waitTicks(4);
			server(p -> { p.setGameMode(GameType.ADVENTURE); return 0; });
		}
		// Sin elegir mapa, al acabar toca otro
		server(p -> { Ffa.wanted = ""; ((Ffa) Game.current()).finish("prueba"); return 0; });
		ctx.waitTicks(270);
		check("al acabar cambia de mapa", !((Ffa) Game.current()).field().id.equals(from == 0 ? "nieve" : "centro"), ((Ffa) Game.current()).field().id);
		var f = ((Ffa) Game.current()).field();
		check("y todos aparecen en el nuevo", server(p -> Math.abs(p.getX() - f.cx) < f.halfX), server(p -> p.position()));
		ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_N); ctx.waitTicks(6); ctx.takeScreenshot("73_modos");
		ctx.runOnClient(mc -> mc.disconnectFromWorld(Component.literal("fin"))); ctx.waitTicks(20);
		System.setProperty("armas.menuOriginal", "true");
		ctx.runOnClient(mc -> mc.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen()));
		if (!failures.isEmpty()) throw new AssertionError("Fallos: " + failures);
	}
}
