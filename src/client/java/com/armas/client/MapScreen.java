package com.armas.client;

import com.armas.Net;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Mapa grande del modo actual. Un clic pone o quita una marca. */
public class MapScreen extends UiScreen {
	private int x, y, w, h;
	private float s = 1;
	public MapScreen() { super("Mapa"); }

	@Override public boolean keyPressed(KeyEvent e) { if (GunClient.MAP.matches(e)) { onClose(); return true; } return super.keyPressed(e); }
	@Override public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		var m = MapView.map;
		if (m == null || e.x() < x || e.x() >= x + w || e.y() < y || e.y() >= y + h) return super.mouseClicked(e, twice);
		clickSound();
		ClientPlayNetworking.send(new Net.Ping((float) (m.x() + (e.x() - x) / s), (float) (m.z() + (e.y() - y) / s)));
		return true;
	}

	@Override protected void draw(GuiGraphicsExtractor g, float delta) {
		var m = MapView.map;
		if (m == null) { Ui.text(g, "El mapa está llegando...", width / 2f, height / 2f, 1, Ui.GRAY, 1); return; }
		int side = width > 380 ? 100 : 0;
		s = Math.min((height - 34) / (float) m.h(), (width - 20 - side) / (float) m.w());
		w = Math.round(m.w() * s); h = Math.round(m.h() * s); x = (width - w - side) / 2; y = 24;
		Ui.text(g, m.name().toUpperCase(), x, 7, 1.4f, Ui.GOLD, 0);
		MapView.draw(g, x, y, w, h, m.x() + m.w() / 2.0, m.z() + m.h() / 2.0, s, true, delta, mx, my);
		if (side == 0) return;
		int lx = x + w + 8, ly = y;
		Ui.panel(g, lx, ly, side - 8, h);
		Ui.text(g, "LEYENDA", lx + 6, ly + 6, .85f, Ui.GOLD, 0); ly += 20;
		var kinds = MapView.marks.stream().map(k -> k.kind()).distinct().toList();
		record Row(int kind, int color, String text) {}
		for (Row r : List.of(new Row(-1, Ui.GOLD, "Tú"), new Row(Net.MATE, Ui.BLUE, "Compañeros"), new Row(Net.ENEMY, Ui.RED, "Enemigos"), new Row(Net.SHOP, Ui.GREEN, "Compras"), new Row(Net.DOOR, Ui.GOLD, "Puerta y precio"), new Row(Net.DROP, Ui.GOLD, "Suministros"), new Row(Net.ZONE, Ui.WHITE, "Próxima zona"), new Row(Net.RIDE, Ui.GREEN, "Vehículos cercanos"), new Row(Net.ROUTE, Ui.WHITE, "Ruta del avión"), new Row(Net.CLUE, Ui.GOLD, "Silbido de una presa"))) {
			if (r.kind >= 0 && !kinds.contains(r.kind)) continue;
			g.fill(lx + 6, ly + 1, lx + 11, ly + 6, r.color); Ui.text(g, r.text, lx + 16, ly, .8f, Ui.WHITE, 0); ly += 12;
		}
		if (minecraft.level.getWorldBorder().getSize() < 1000) { g.outline(lx + 6, ly + 1, 5, 5, Ui.RED); Ui.text(g, "Zona actual", lx + 16, ly, .8f, Ui.WHITE, 0); ly += 12; }
		Ui.text(g, "Clic: marcar un sitio", lx + 6, y + h - 24, .75f, Ui.GRAY, 0);
		Ui.text(g, GunClient.MAP.getTranslatedKeyMessage().getString() + ": cerrar", lx + 6, y + h - 13, .75f, Ui.GRAY, 0);
	}
}
