package com.armas.client;

import com.armas.Net;
import com.armas.game.Game;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

/** El anfitrión elige el modo; todos pasan a él sin desconectarse. */
public class ModeScreen extends UiScreen {
	private static final String[][] MODES = {{"ffa", "TODOS CONTRA TODOS", "Gana quien llegue a 20 bajas"}, {"duel", "DUELO POR EQUIPOS", "Rojo contra azul, a 40 bajas"}, {"race", "CARRERA DE ARMAS", "Cada baja, un arma nueva"}, {"zombies", "ZOMBIES", "Cooperativo por rondas"}, {"royale", "BATTLE ROYALE", "Gana el último en pie"}, {"lobby", "LOBBY", "Campo de tiro"}};

	public ModeScreen() { super("Elegir modo"); }

	public static boolean canOpen(Minecraft mc) { return mc.getSingleplayerServer() != null && Game.active(); }

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.MODE.matches(e)) { onClose(); return true; }
		return super.keyPressed(e);
	}

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int w = 130, h = 92, gap = 6, y = height / 2 - h - gap / 2 + 8;
		Ui.text(g, "ELIGE MODO", width / 2f, y - 24, 1.6f, Ui.WHITE, 1);
		Ui.text(g, "Todos pasan a él sin desconectarse", width / 2f, y - 9, .8f, Ui.GRAY, 1);
		for (int i = 0; i < MODES.length; i++) {
			int row = i / 3, n = 3, x = width / 2 - (n * w + (n - 1) * gap) / 2 + i % 3 * (w + gap), cy = y + row * (h + gap);
			String id = MODES[i][0];
			boolean hover = cell("modo:" + id, x, cy, w, h, () -> { ClientPlayNetworking.send(new Net.Mode(id)); onClose(); });
			g.blit(Ui.image("mini_" + id), x, cy, x + w, cy + h, 0, 1, 0, 1);
			g.fillGradient(x, cy + (hover ? 20 : 34), x + w, cy + h, 0x000C0E12, 0xF50C0E12);
			if (!hover) g.fill(x, cy, x + w, cy + h, 0x380C0E12);
			g.outline(x, cy, w, h, hover ? Ui.GOLD : Ui.LINE);
			Ui.text(g, MODES[i][1], x + 8, cy + h - 25, 1.05f, hover ? Ui.GOLD : Ui.WHITE, 0);
			Ui.text(g, MODES[i][2], x + 8, cy + h - 12, .75f, 0xFFC0C7CF, 0);
		}
	}
}
