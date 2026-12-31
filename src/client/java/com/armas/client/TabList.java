package com.armas.client;

import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;

/** Marcador al mantener Tab. */
final class TabList {
	static void row(GuiGraphicsExtractor g, PlayerInfo p, String value, int x, int y, int w) {
		PlayerFaceExtractor.extractRenderState(g, p.getSkin(), x, y, 9);
		String name = p.getProfile().name();
		boolean me = Minecraft.getInstance().player != null && name.equals(Minecraft.getInstance().player.getScoreboardName());
		Ui.text(g, Ui.fit(name, w - 70), x + 14, y + 1, me ? Ui.GOLD : Ui.WHITE);
		if (!value.isEmpty()) Ui.text(g, value, x + w - 22, y + 1, 1, Ui.WHITE, 2);
		if (name.startsWith("Bot ")) { Ui.text(g, "BOT", x + w, y + 2, .7f, Ui.DIM, 2); return; }
		int ms = p.getLatency(), bars = ms < 80 ? 4 : ms < 150 ? 3 : ms < 300 ? 2 : 1, c = bars > 2 ? Ui.GREEN : bars == 2 ? Ui.GOLD : Ui.RED;
		for (int i = 0; i < 4; i++) g.fill(x + w - 12 + i * 3, y + 7 - i * 2, x + w - 10 + i * 3, y + 9, i < bars ? c : 0xFF3A424E);
	}

	/** El valor de cada jugador sale del marcador, cuyas líneas son "valor  nombre". */
	static String value(String name) {
		for (String l : GunClient.board.lines()) { String[] s = l.split("  ", 2); if (s.length == 2 && s[1].startsWith(name)) return s[0]; }
		return "";
	}
	private static int number(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; } }

	static void draw(GuiGraphicsExtractor g, Minecraft mc) {
		if (mc.getConnection() == null) return;
		var players = mc.getConnection().getListedOnlinePlayers().stream().sorted(Comparator.comparingInt(p -> -number(value(p.getProfile().name())))).limit(16).toList();
		int w = 240, x = (g.guiWidth() - w) / 2, y = 44, h = 30 + players.size() * 14;
		g.fill(x, y, x + w, y + h, 0xF0161A21); g.fill(x, y, x + w, y + 2, Ui.GOLD);
		Ui.text(g, GunClient.board.title(), x + 10, y + 9, 1.1f, Ui.WHITE, 0);
		Ui.text(g, players.size() + (players.size() == 1 ? " jugador" : " jugadores"), x + w - 10, y + 10, .85f, Ui.GRAY, 2);
		for (int i = 0; i < players.size(); i++) row(g, players.get(i), value(players.get(i).getProfile().name()), x + 10, y + 25 + i * 14, w - 20);
	}
}
