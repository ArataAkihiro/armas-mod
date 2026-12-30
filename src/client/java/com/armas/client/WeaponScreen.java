package com.armas.client;

import com.armas.Armas;
import com.armas.AttachmentItem;
import com.armas.GunItem;
import com.armas.Net;
import com.armas.game.Game;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Equipamiento: accesorios del arma y, en todos contra todos, elección de armas. */
public class WeaponScreen extends Screen {
	/** Zona pulsable. Se recalculan en cada fotograma porque el inventario cambia con el menú abierto. */
	public record Cell(String key, int x, int y, int w, int h, Runnable run) { boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; } }

	private static final int GOLD = 0xFFF2A93B, WHITE = 0xFFFFFFFF, GRAY = 0xFF9098A0, PANEL = 0xB0181C22, HOVER = 0xD03A434E;
	private static final String[][] CLASSES = {{"ar", "Asalto"}, {"smg", "Subfusil"}, {"sg", "Escopeta"}, {"dmr", "Tirador"}, {"sr", "Francotirador"}, {"lmg", "Ligera"}, {"pistol", "Pistola"}};
	private static String mainGun = "", sideGun = "", cls = "ar";
	private final List<Cell> cells = new ArrayList<>();
	private boolean choosing;
	private int gunSlot;
	private Component tip;

	public WeaponScreen() {
		super(Component.literal("Equipamiento"));
		choosing = canChoose() && mainGun.isEmpty();
	}

	public static boolean canChoose() { return GunClient.board.title().equals(Game.FFA_TITLE) || GunClient.board.title().equals(Game.LOBBY_TITLE); }
	public List<Cell> cells() { return List.copyOf(cells); }
	static void forget() { mainGun = sideGun = ""; }

	@Override protected void init() { gunSlot = minecraft.player.getInventory().getSelectedSlot(); }
	@Override public boolean isPauseScreen() { return false; }

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		for (Cell c : List.copyOf(cells)) if (c.run != null && c.in(e.x(), e.y())) { c.run.run(); return true; }
		return super.mouseClicked(e, twice);
	}

	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.EQUIP.matches(e) || minecraft.options.keyInventory.matches(e)) { onClose(); return true; }
		return super.keyPressed(e);
	}

	private boolean cell(GuiGraphicsExtractor g, String key, int x, int y, int w, int h, boolean on, int mx, int my, Runnable run) {
		Cell c = new Cell(key, x, y, w, h, run);
		cells.add(c);
		boolean hover = c.in(mx, my);
		g.fill(x, y, x + w, y + h, hover && run != null ? HOVER : PANEL);
		if (on) g.outline(x, y, w, h, GOLD);
		return hover;
	}

	private void icon(GuiGraphicsExtractor g, ItemStack s, int x, int y, float scale) {
		g.pose().pushMatrix(); g.pose().translate(x, y); g.pose().scale(scale, scale); g.item(s, 0, 0); g.pose().popMatrix();
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		cells.clear(); tip = null;
		if (!canChoose()) choosing = false;
		int w = Math.min(400, width - 16), x = (width - w) / 2, y = Math.max(6, (height - 226) / 2);
		cell(g, "tab:accesorios", x, y, 100, 16, !choosing, mx, my, () -> choosing = false);
		g.centeredText(font, "Accesorios", x + 50, y + 4, choosing ? GRAY : WHITE);
		if (canChoose()) {
			cell(g, "tab:armas", x + 104, y, 100, 16, choosing, mx, my, () -> choosing = true);
			g.centeredText(font, "Elegir armas", x + 154, y + 4, choosing ? WHITE : GRAY);
		}
		if (choosing) choose(g, x, y + 22, w, mx, my); else attachments(g, x, y + 22, w, mx, my);
		if (tip != null) g.setTooltipForNextFrame(font, tip, mx, my);
	}

	private void choose(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		int cw = (w - 6 * 2) / 7;
		for (int i = 0; i < 7; i++) {
			String id = CLASSES[i][0];
			cell(g, "clase:" + id, x + i * (cw + 2), y, cw, 16, cls.equals(id), mx, my, () -> cls = id);
			g.pose().pushMatrix(); g.pose().translate(x + i * (cw + 2) + cw / 2f, y + 5); g.pose().scale(.7f, .7f); g.centeredText(font, CLASSES[i][1], 0, 0, cls.equals(id) ? WHITE : GRAY); g.pose().popMatrix();
		}
		var guns = Armas.GUNS.stream().filter(q -> q.stats.cls().equals(cls)).toList();
		int cols = 5, gw = (w - (cols - 1) * 3) / cols, i = 0;
		for (GunItem gun : guns) {
			String id = gun.stats.id();
			boolean pistol = cls.equals("pistol");
			int cx = x + i % cols * (gw + 3), cy = y + 21 + i / cols * 43;
			ItemStack s = Armas.loaded(gun);
			if (cell(g, "arma:" + id, cx, cy, gw, 40, id.equals(pistol ? sideGun : mainGun), mx, my, () -> {
				if (pistol) sideGun = id; else mainGun = id;
				ClientPlayNetworking.send(new Net.Loadout(mainGun, sideGun));
			})) tip = Component.literal("Daño " + Math.round(gun.stats.damage()) + (gun.stats.pellets() > 1 ? " x" + gun.stats.pellets() : "") + " · " + Math.round(60 / gun.stats.interval()) + " dpm · cargador " + gun.stats.mag());
			icon(g, s, cx + gw / 2 - 12, cy + 2, 1.5f);
			g.centeredText(font, s.getHoverName(), cx + gw / 2, cy + 29, WHITE);
			i++;
		}
		String a = mainGun.isEmpty() ? "al azar" : new ItemStack(Armas.ITEMS.get(mainGun)).getHoverName().getString(), b = sideGun.isEmpty() ? "al azar" : new ItemStack(Armas.ITEMS.get(sideGun)).getHoverName().getString();
		g.text(font, "Principal: " + a + "   Pistola: " + b, x, y + 21 + 43 * 4 + 1, GOLD);
	}

	private void attachments(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		var inv = minecraft.player.getInventory();
		List<Integer> guns = new ArrayList<>();
		for (int i = 0; i < 36; i++) if (inv.getItem(i).getItem() instanceof GunItem) guns.add(i);
		if (guns.isEmpty()) { g.centeredText(font, "No llevas ningún arma", x + w / 2, y + 60, GRAY); return; }
		if (!guns.contains(gunSlot)) gunSlot = guns.getFirst();
		for (int i = 0; i < Math.min(5, guns.size()); i++) {
			int slot = guns.get(i);
			cell(g, "llevo:" + slot, x, y + i * 27, 84, 24, slot == gunSlot, mx, my, () -> gunSlot = slot);
			g.item(inv.getItem(slot), x + 3, y + i * 27 + 4);
			g.text(font, font.plainSubstrByWidth(inv.getItem(slot).getHoverName().getString(), 58), x + 23, y + i * 27 + 8, WHITE);
		}
		ItemStack gun = inv.getItem(gunSlot);
		GunItem item = (GunItem) gun.getItem();
		int left = x + 90, right = w - 90;
		g.fill(left, y, left + right, y + 82, PANEL);
		icon(g, gun, left + right / 2 - 36, y - 2, 4.5f);
		g.text(font, gun.getHoverName(), left + 6, y + 6, GOLD);
		g.text(font, "Daño " + Math.round(item.stats.damage()) + "  ·  cargador " + item.magSize(gun) + "  ·  retroceso " + Math.round(item.recoil(gun) * 100) + "  ·  recarga " + String.format("%.1f", item.reloadTicks(gun) / 20f) + " s", left + 6, y + 70, GRAY);
		int sw = (right - 4 * 3) / 5;
		for (int i = 0; i < 5; i++) {
			char s = GunItem.SLOTS.charAt(i);
			boolean ok = item.stats.slots().indexOf(s) >= 0;
			String id = GunItem.attachment(gun, s);
			int sx = left + i * (sw + 3), sy = y + 86;
			boolean hover = cell(g, "ranura:" + s, sx, sy, sw, 40, !id.isEmpty(), mx, my, ok && !id.isEmpty() ? () -> ClientPlayNetworking.send(new Net.Attach(gunSlot, i(s), "")) : null);
			g.pose().pushMatrix(); g.pose().translate(sx + sw / 2f, sy + 30); g.pose().scale(.75f, .75f); g.centeredText(font, GunItem.slotName(s), 0, 0, ok ? WHITE : 0xFF50565E); g.pose().popMatrix();
			if (!id.isEmpty()) { icon(g, new ItemStack(Armas.ITEMS.get(id)), sx + sw / 2 - 12, sy + 3, 1.5f); if (hover) tip = Component.translatable("item.armas." + id).append(" (clic para quitar)"); }
			else g.centeredText(font, ok ? "+" : "—", sx + sw / 2, sy + 12, ok ? GRAY : 0xFF50565E);
		}
		g.text(font, "Tus accesorios para esta arma", left, y + 132, GRAY);
		List<String> have = new ArrayList<>();
		for (int i = 0; i < 36; i++) if (inv.getItem(i).getItem() instanceof AttachmentItem a && item.stats.slots().indexOf(a.slot) >= 0 && !have.contains(a.id)) have.add(a.id);
		if (have.isEmpty()) g.text(font, "Ninguno: búscalos por el mapa", left, y + 146, 0xFF686F78);
		for (int i = 0; i < have.size(); i++) {
			String id = have.get(i);
			AttachmentItem a = (AttachmentItem) Armas.ITEMS.get(id);
			int ax = left + i % 10 * 28, ay = y + 144 + i / 10 * 28;
			if (cell(g, "poner:" + id, ax, ay, 25, 25, false, mx, my, () -> ClientPlayNetworking.send(new Net.Attach(gunSlot, i(a.slot), id)))) tip = Component.translatable("item.armas." + id).append(" · " + GunItem.slotName(a.slot));
			icon(g, new ItemStack(a), ax + 2, ay + 2, 1.3f);
		}
	}

	private static int i(char slot) { return GunItem.SLOTS.indexOf(slot); }
}
