package com.armas.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** Pantalla dibujada a mano: las zonas pulsables se recalculan en cada fotograma. */
public abstract class UiScreen extends Screen {
	/** slot: casilla del inventario que representa, o -1. */
	public record Cell(String key, int x, int y, int w, int h, Runnable run, int slot) {
		boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
	}
	protected final List<Cell> cells = new ArrayList<>();
	protected int mx, my;

	protected UiScreen(String title) { super(Component.literal(title)); }

	public List<Cell> cells() { return List.copyOf(cells); }
	@Override public boolean isPauseScreen() { return false; }

	protected abstract void draw(GuiGraphicsExtractor g, float delta);

	@Override
	public final void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		mx = mouseX; my = mouseY;
		cells.clear();
		draw(g, delta);
		super.extractRenderState(g, mouseX, mouseY, delta);
	}

	protected boolean cell(String key, int x, int y, int w, int h, Runnable run) { return cell(key, x, y, w, h, run, -1); }
	protected boolean cell(String key, int x, int y, int w, int h, Runnable run, int slot) {
		Cell c = new Cell(key, x, y, w, h, run, slot);
		cells.add(c);
		return c.in(mx, my);
	}
	protected Cell at(double x, double y) { for (int i = cells.size() - 1; i >= 0; i--) if (cells.get(i).in(x, y)) return cells.get(i); return null; }

	protected void button(GuiGraphicsExtractor g, String key, int x, int y, int w, int h, String text, boolean main, Runnable run) {
		boolean hover = cell(key, x, y, w, h, run);
		if (main) g.fill(x, y, x + w, y + h, hover ? 0xFFFFC25E : Ui.GOLD); else Ui.tile(g, x, y, w, h, hover, false);
		Ui.text(g, Ui.fit(text, w - 6), x + w / 2f, y + (h - 8) / 2f, 1, main ? 0xFF14171C : Ui.WHITE, 1);
	}

	/** Entrada grande de menú, con descripción. */
	protected void entry(GuiGraphicsExtractor g, String key, int x, int y, String text, String info, Runnable run) {
		boolean hover = cell(key, x, y, 210, 26, run);
		if (hover) { g.fillGradient(x - 8, y, x + 202, y + 26, 0x60F2A93B, 0x30F2A93B); g.fill(x - 8, y, x - 5, y + 26, Ui.GOLD); }
		Ui.text(g, text, x + (hover ? 4 : 0), y + 3, 1.5f, hover ? Ui.WHITE : 0xFFD5DAE0, 0);
		Ui.text(g, info, x + (hover ? 4 : 0), y + 17, .75f, Ui.GRAY, 0);
	}

	protected void clickSound() { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.2f)); }

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		Cell c = at(e.x(), e.y());
		if (c != null && c.run != null && c.slot < 0) { clickSound(); c.run.run(); return true; }
		return super.mouseClicked(e, twice);
	}
}
