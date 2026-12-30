package com.armas.client;

import com.armas.Net;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** El anfitrión elige el modo; todos pasan a él sin desconectarse. */
public class ModeScreen extends Screen {
	private static final String[][] MODES = {{"ffa", "Todos contra todos", "Barrio. Gana quien llegue a 20 bajas."}, {"race", "Carrera de armas", "Cada baja te da la siguiente arma."},
		{"zombies", "Zombies", "Cooperativo por rondas. Compra armas y abre zonas."}, {"royale", "Battle royale", "Isla grande. Gana el último en pie."}, {"lobby", "Volver al lobby", "Campo de tiro para esperar y probar armas."}};
	private final List<WeaponScreen.Cell> cells = new ArrayList<>();

	public ModeScreen() { super(Component.literal("Elegir modo")); }

	public static boolean canOpen(Minecraft mc) { return mc.getSingleplayerServer() != null && Game.active(); }
	public List<WeaponScreen.Cell> cells() { return List.copyOf(cells); }
	@Override public boolean isPauseScreen() { return false; }

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		for (var c : List.copyOf(cells)) if (c.in(e.x(), e.y())) { c.run().run(); return true; }
		return super.mouseClicked(e, twice);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.MODE.matches(e)) { onClose(); return true; }
		return super.keyPressed(e);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		cells.clear();
		int w = Math.min(300, width - 20), x = (width - w) / 2, y = Math.max(20, height / 2 - 96);
		g.centeredText(font, "Elige modo para todos", width / 2, y - 12, 0xFFF2A93B);
		for (int i = 0; i < MODES.length; i++) {
			String id = MODES[i][0];
			var c = new WeaponScreen.Cell("modo:" + id, x, y + i * 37, w, 33, () -> { ClientPlayNetworking.send(new Net.Mode(id)); onClose(); });
			cells.add(c);
			boolean hover = c.in(mx, my);
			g.fill(x, c.y(), x + w, c.y() + 33, hover ? 0xD03A434E : 0xB0181C22);
			if (hover) g.outline(x, c.y(), w, 33, 0xFFF2A93B);
			g.text(font, MODES[i][1], x + 10, c.y() + 7, 0xFFFFFFFF);
			g.text(font, MODES[i][2], x + 10, c.y() + 19, 0xFF9098A0);
		}
	}
}
