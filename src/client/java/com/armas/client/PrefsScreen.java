package com.armas.client;

import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;

/** Ajustes del juego, con la mira dibujada tal como quedará. */
public class PrefsScreen extends UiScreen {
	private final Screen parent;
	public PrefsScreen(Screen parent) { super("Ajustes"); this.parent = parent; }
	@Override public void onClose() { Prefs.save(); minecraft.gui.setScreen(parent); }
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { if (minecraft.level == null) MenuScreen.backdrop(g, width, height, .45f); else g.fill(0, 0, width, height, 0xB0101318); }

	private void row(GuiGraphicsExtractor g, String key, String name, String info, String value, int x, int y, int w, Runnable less, Runnable more) {
		g.fill(x, y, x + w, y + 24, 0xB01C222B);
		Ui.text(g, name, x + 8, y + 4, 1, Ui.WHITE, 0); Ui.text(g, info, x + 8, y + 15, .65f, Ui.GRAY, 0);
		button(g, key + ":menos", x + w - 116, y + 4, 18, 16, "<", false, less); Ui.text(g, value, x + w - 60, y + 8, 1, Ui.GOLD, 1); button(g, key + ":mas", x + w - 22, y + 4, 18, 16, ">", false, more);
	}
	private void slide(GuiGraphicsExtractor g, String key, String name, String info, int v, int step, int lo, int hi, IntConsumer set, int x, int y, int w) { row(g, key, name, info, v + "%", x, y, w, () -> set.accept(Math.max(lo, v - step)), () -> set.accept(Math.min(hi, v + step))); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		var p = Prefs.me; int w = Math.min(330, width - 24), side = width > 460 ? 92 : 0, x = (width - w - side) / 2, y = Math.max(6, height / 2 - 122), n = Prefs.COLORS.length;
		Ui.text(g, "AJUSTES", x, y, 1.6f, Ui.GOLD, 0); y += 18;
		slide(g, "aim", "Sensibilidad al apuntar", "Con mira normal, punto rojo u holográfica", p.aim, 10, 20, 200, v -> p.aim = v, x, y, w); y += 25;
		slide(g, "scope", "Sensibilidad con aumento", "Con miras x2, x4 y x8", p.scope, 10, 20, 200, v -> p.scope = v, x, y, w); y += 25;
		row(g, "color", "Color de la mira", "", Prefs.COLOR_NAMES[p.color], x, y, w, () -> p.color = (p.color + n - 1) % n, () -> p.color = (p.color + 1) % n); y += 25;
		slide(g, "cross", "Tamaño de la mira", "", p.cross, 25, 50, 200, v -> p.cross = v, x, y, w); y += 25;
		row(g, "dot", "Punto en el centro", "", p.dot ? "Sí" : "No", x, y, w, () -> p.dot = !p.dot, () -> p.dot = !p.dot); y += 25;
		slide(g, "hud", "Tamaño de la interfaz", "Munición, vida, mapa y avisos", p.hud, 10, 70, 140, v -> p.hud = v, x, y, w); y += 25;
		row(g, "shake", "Sacudida al recibir daño", "", p.shake ? "Sí" : "No", x, y, w, () -> p.shake = !p.shake, () -> p.shake = !p.shake); y += 25;
		button(g, "ajustes:mc", x, y + 3, w / 2 - 3, 18, "Controles, vídeo y sonido", false, () -> { Prefs.save(); minecraft.gui.setScreen(new OptionsScreen(this, minecraft.options)); });
		button(g, "ajustes:volver", x + w / 2 + 3, y + 3, w / 2 - 3, 18, "LISTO", true, this::onClose);
		if (side > 0) { int px = x + w + 8, py = Math.max(24, height / 2 - 104); g.fillGradient(px, py, px + 84, py + 84, 0xFF55606E, 0xFF2C343F); GunHud.cross(g, px + 42, py + 42, 6); Ui.text(g, "Así se verá", px + 42, py + 88, .75f, Ui.GRAY, 1); }
	}
}
