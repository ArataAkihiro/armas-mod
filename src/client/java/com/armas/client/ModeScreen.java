package com.armas.client;

import com.armas.Net;
import com.armas.game.Game;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

/** El anfitrión elige el modo; todos pasan a él sin desconectarse. */
public class ModeScreen extends UiScreen {
	private static final String[][] MODES = {{"ffa", "TODOS CONTRA TODOS", "Gana quien llegue a 20 bajas"}, {"duel", "DUELO POR EQUIPOS", "Rojo contra azul, a 40 bajas"}, {"race", "CARRERA DE ARMAS", "Cada baja, un arma nueva"}, {"zombies", "ZOMBIES", "Cooperativo por rondas"}, {"royale", "BATTLE ROYALE", "Gana el último en pie"}, {"prop", "PROP HUNT", "Disfrázate de bloque o caza"}, {"lobby", "LOBBY", "Campo de tiro"}};

	private static int map; // 0 al azar
	private static String mapName() { return map == 0 ? "Distinto cada partida" : com.armas.game.Field.title(com.armas.game.Field.IDS.get(map - 1)); }
	private static String mapId() { return map == 0 ? "azar" : com.armas.game.Field.IDS.get(map - 1); }

	public ModeScreen() { super("Elegir modo"); }

	public static boolean canOpen(Minecraft mc) { return mc.getSingleplayerServer() != null && Game.active(); }

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.MODE.matches(e)) { onClose(); return true; }
		return super.keyPressed(e);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int n = 4, gap = 6, w = Math.min(130, (width - 24 - 3 * gap) / n), h = Math.min(92, (height - 76) / 2), y = Math.max(34, height / 2 - h - gap / 2 + 2);
		Ui.text(g, "ELIGE MODO", width / 2f, y - 24, 1.6f, Ui.WHITE, 1);
		Ui.text(g, "Todos pasan a él sin desconectarse", width / 2f, y - 9, .8f, Ui.GRAY, 1);
		for (int i = 0; i < MODES.length; i++) {
			int row = i / n, x = width / 2 - (n * w + (n - 1) * gap) / 2 + i % n * (w + gap), cy = y + row * (h + gap);
			String id = MODES[i][0];
			boolean hover = cell("modo:" + id, x, cy, w, h, () -> { ClientPlayNetworking.send(new Net.Mode(id.equals("ffa") || id.equals("duel") || id.equals("race") || id.equals("prop") ? id + "@" + mapId() : id)); onClose(); });
			g.blit(Ui.image("mini_" + id), x, cy, x + w, cy + h, 0, 1, 0, 1);
			g.fillGradient(x, cy + (hover ? 20 : 34), x + w, cy + h, 0x000C0E12, 0xF50C0E12);
			if (!hover) g.fill(x, cy, x + w, cy + h, 0x380C0E12);
			g.outline(x, cy, w, h, hover ? Ui.GOLD : Ui.LINE);
			Ui.text(g, MODES[i][1], x + 8, cy + h - 25, Math.min(1.05f, (w - 14f) / Ui.font().width(MODES[i][1])), hover ? Ui.GOLD : Ui.WHITE, 0);
			Ui.text(g, MODES[i][2], x + 8, cy + h - 12, Math.min(.75f, (w - 14f) / Ui.font().width(MODES[i][2])), 0xFFC0C7CF, 0);
		}
		int bw = n * w + (n - 1) * gap, bx = width / 2 - bw / 2, by = y + 2 * h + gap + 6;
		boolean hover = cell("mapa", bx, by, bw, 18, () -> map = (map + 1) % (com.armas.game.Field.IDS.size() + 1));
		g.fill(bx, by, bx + bw, by + 18, 0xB0101318); g.outline(bx, by, bw, 18, hover ? Ui.GOLD : Ui.LINE);
		Ui.text(g, "MAPA DE TIROTEO Y PROP HUNT", bx + 8, by + 5, .85f, Ui.GRAY, 0);
		Ui.text(g, mapName() + "  >", bx + bw - 8, by + 5, .95f, hover ? Ui.GOLD : Ui.WHITE, 2);
	}
}
