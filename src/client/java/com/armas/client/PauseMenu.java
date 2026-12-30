package com.armas.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;

/** Menú de Esc. */
public class PauseMenu extends UiScreen {
	private long copied;
	public PauseMenu() { super("Pausa"); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int x = Math.max(28, width / 12), y = Math.max(8, height / 2 - 100);
		g.fillGradient(0, 0, width, height, 0x80101318, 0xD0101318);
		Ui.text(g, "PAUSA", x, y, 2.6f, Ui.GOLD, 0);
		y += 34;
		entry(g, "pausa:seguir", x, y, "SEGUIR JUGANDO", "Volver a la partida", this::onClose); y += 28;
		entry(g, "pausa:equipo", x, y, "EQUIPO", "Armas, accesorios y mochila", () -> { if (!minecraft.player.isSpectator()) minecraft.gui.setScreen(new WeaponScreen()); }); y += 28;
		if (ModeScreen.canOpen(minecraft)) { entry(g, "pausa:modo", x, y, "CAMBIAR DE MODO", "Solo tú, como anfitrión", () -> minecraft.gui.setScreen(new ModeScreen())); y += 28; }
		entry(g, "pausa:opciones", x, y, "OPCIONES", "Controles, vídeo y sonido", () -> minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options))); y += 28;
		entry(g, "pausa:salir", x, y, "SALIR", minecraft.getSingleplayerServer() != null ? "Cierra la partida para todos" : "Volver al menú", () -> minecraft.disconnectFromWorld(Component.literal("Saliendo...")));

		int w = 170, px = width - w - Math.max(16, width / 16), py = Math.max(8, height / 2 - 100);
		if (px < x + 200) px = x + 206;
		w = Math.min(w, width - px - 6);
		if (minecraft.getSingleplayerServer() != null) {
			Ui.panel(g, px, py, w, 58);
			Ui.text(g, "INVITA A TUS AMIGOS", px + 8, py + 7, .85f, Ui.GOLD, 0);
			String a = Invite.address();
			Ui.text(g, Ui.fit(a == null ? "Conectando a internet..." : a, w - 16), px + 8, py + 20, .95f, a == null ? Ui.GRAY : Ui.WHITE, 0);
			boolean done = System.currentTimeMillis() - copied < 2000;
			if (a != null) button(g, "pausa:copiar", px + 8, py + 35, w - 16, 17, done ? "¡COPIADA!" : "COPIAR DIRECCIÓN", true, () -> { minecraft.keyboardHandler.setClipboard(a); copied = System.currentTimeMillis(); });
			py += 64;
		}
		var players = minecraft.getConnection() == null ? List.<net.minecraft.client.multiplayer.PlayerInfo>of() : minecraft.getConnection().getListedOnlinePlayers().stream().limit(9).toList();
		Ui.panel(g, px, py, w, 20 + players.size() * 13);
		Ui.text(g, "JUGADORES  " + players.size(), px + 8, py + 7, .85f, Ui.GOLD, 0);
		for (int i = 0; i < players.size(); i++) TabList.row(g, players.get(i), "", px + 8, py + 19 + i * 13, w - 16);
	}
}
