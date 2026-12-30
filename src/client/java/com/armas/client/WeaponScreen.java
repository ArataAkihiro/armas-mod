package com.armas.client;

import com.armas.Armas;
import com.armas.AttachmentItem;
import com.armas.GunItem;
import com.armas.HealItem;
import com.armas.Net;
import com.armas.game.Game;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

/** Inventario del juego: personaje, armas con sus accesorios y mochila. Sustituye al de Minecraft. */
public class WeaponScreen extends UiScreen {
	private static final int W = 408, H = 226, HEAD = 100, CHEST = 101;
	private static final String[][] CLASSES = {{"ar", "Asalto"}, {"smg", "Subfusil"}, {"sg", "Escopeta"}, {"dmr", "Tirador"}, {"sr", "Precisión"}, {"lmg", "Ligera"}, {"pistol", "Pistola"}};
	private static final int[][] PROTECTION = {{0, 1, 2, 3}, {0, 3, 6, 8}};
	private static String mainGun = "", sideGun = "", cls = "ar";
	private boolean choosing;
	private int gunSlot = -1;
	private Cell press;
	private double pressX, pressY;
	private boolean dragging;
	private ItemStack hovered = ItemStack.EMPTY;

	public WeaponScreen() {
		super("Equipo");
		choosing = canChoose() && mainGun.isEmpty();
	}

	public static boolean canChoose() { return GunClient.board.title().equals(Game.FFA_TITLE) || GunClient.board.title().equals(Game.LOBBY_TITLE); }
	static void forget() { mainGun = sideGun = ""; }

	// ---- entrada ----
	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
		Cell c = at(e.x(), e.y());
		if (c != null && c.slot() >= 0 && e.button() == InputConstants.MOUSE_BUTTON_LEFT) { press = c; pressX = e.x(); pressY = e.y(); dragging = false; return true; }
		return super.mouseClicked(e, twice);
	}
	@Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
		if (press != null && !stack(press.slot()).isEmpty() && Math.hypot(e.x() - pressX, e.y() - pressY) > 4) dragging = true;
		return press != null || super.mouseDragged(e, dx, dy);
	}
	@Override public boolean mouseReleased(MouseButtonEvent e) {
		if (press == null) return super.mouseReleased(e);
		Cell from = press, to = at(e.x(), e.y());
		boolean drag = dragging;
		press = null; dragging = false;
		if (!drag) { clickSound(); if (from.run() != null) from.run().run(); return true; }
		int x = (width - W) / 2, y = top();
		if (to != null && to.slot() >= 0) { clickSound(); move(from.slot(), to.slot()); }
		else if (e.x() < x - 4 || e.x() > x + W + 4 || e.y() < y - 4 || e.y() > y + H + 4) drop(from.slot());
		return true;
	}
	@Override
	public boolean keyPressed(KeyEvent e) {
		if (GunClient.EQUIP.matches(e) || minecraft.options.keyInventory.matches(e)) { onClose(); return true; }
		Cell c = at(mx, my);
		if (minecraft.options.keyDrop.matches(e) && c != null && c.slot() >= 0) { drop(c.slot()); return true; }
		return super.keyPressed(e);
	}

	// ---- acciones: usan los mismos mensajes que el inventario normal, así que el servidor los valida ----
	private static int menuSlot(int i) { return i == HEAD ? 5 : i == CHEST ? 6 : i < 9 ? 36 + i : i; }
	private ItemStack stack(int i) {
		var p = minecraft.player;
		return i < 0 ? ItemStack.EMPTY : i == HEAD ? p.getItemBySlot(EquipmentSlot.HEAD) : i == CHEST ? p.getItemBySlot(EquipmentSlot.CHEST) : p.getInventory().getItem(i);
	}
	private void send(int slot, int button, ContainerInput input) { minecraft.gameMode.handleContainerInput(minecraft.player.inventoryMenu.containerId, menuSlot(slot), button, input, minecraft.player); }
	private void drop(int slot) { if (!stack(slot).isEmpty()) send(slot, 1, ContainerInput.THROW); }

	private void move(int from, int to) {
		if (from == to) return;
		if (stack(from).getItem() instanceof AttachmentItem a && stack(to).getItem() instanceof GunItem) { attach(to, a); return; }
		send(from, 0, ContainerInput.PICKUP);
		send(to, 0, ContainerInput.PICKUP);
		if (!minecraft.player.inventoryMenu.getCarried().isEmpty()) send(from, 0, ContainerInput.PICKUP);
	}
	private void attach(int gun, AttachmentItem a) {
		if (gun >= 0 && stack(gun).getItem() instanceof GunItem g && g.stats.slots().indexOf(a.slot) >= 0) ClientPlayNetworking.send(new Net.Attach(gun, GunItem.SLOTS.indexOf(a.slot), a.id));
	}

	private void use(int slot) {
		ItemStack s = stack(slot);
		if (s.getItem() instanceof AttachmentItem a) attach(gunSlot, a);
		else if (s.getItem() instanceof GunItem) { if (slot >= 9 && gunSlot >= 0) move(slot, gunSlot); else gunSlot = slot; }
		else if (s.getItem() instanceof HealItem) {
			if (slot < 9) { minecraft.player.getInventory().setSelectedSlot(slot); onClose(); return; }
			for (int i = 0; i < 9; i++) if (stack(i).isEmpty()) { move(slot, i); return; }
		} else if (armor(s)) {
			int worn = minecraft.player.getEquipmentSlotForItem(s) == EquipmentSlot.HEAD ? HEAD : CHEST;
			if (slot == worn || stack(worn).isEmpty()) send(slot, 0, ContainerInput.QUICK_MOVE); else move(slot, worn);
		}
	}
	private boolean armor(ItemStack s) { var e = minecraft.player.getEquipmentSlotForItem(s); return !s.isEmpty() && (e == EquipmentSlot.HEAD || e == EquipmentSlot.CHEST); }

	// ---- dibujo ----
	private int top() { return Math.max(4, (height - H) / 2); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		if (!canChoose()) choosing = false;
		hovered = ItemStack.EMPTY;
		int x = (width - W) / 2, y = top();
		tab(g, "tab:equipo", x, y, "EQUIPO", !choosing, () -> choosing = false);
		if (canChoose()) tab(g, "tab:armas", x + 84, y, "ELEGIR ARMAS", choosing, () -> choosing = true);
		Ui.text(g, minecraft.options.keyInventory.getTranslatedKeyMessage().getString() + " cerrar", x + W, y + 5, .8f, Ui.GRAY, 2);
		if (choosing) choose(g, x, y + 20); else equipment(g, x, y + 20);
		if (dragging && press != null) Ui.icon(g, stack(press.slot()), mx - 12, my - 12, 1.5f);
	}

	private void tab(GuiGraphicsExtractor g, String key, int x, int y, String text, boolean on, Runnable run) {
		boolean hover = cell(key, x, y, 80, 16, run);
		g.fill(x, y, x + 80, y + 16, on ? Ui.PANEL : 0x90161A21);
		g.fill(x, y + 15, x + 80, y + 16, on ? Ui.GOLD : hover ? Ui.GRAY : 0);
		Ui.text(g, text, x + 40, y + 4, 1, on || hover ? Ui.WHITE : Ui.GRAY, 1);
	}

	private void slot(GuiGraphicsExtractor g, int slot, int x, int y, int w, int h, float scale) {
		ItemStack s = stack(slot);
		boolean moving = dragging && press != null && press.slot() == slot;
		String id = s.isEmpty() ? "vacio" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		boolean hover = cell((slot < 9 ? "rapido:" : "obj:") + id, x, y, w, h, () -> use(slot), slot);
		if (hover) hovered = s;
		Ui.tile(g, x, y, w, h, hover, false);
		if (s.isEmpty() || moving) return;
		Ui.icon(g, s, x + (w - 16 * scale) / 2, y + (h - 16 * scale) / 2, scale);
		int level = Armas.armorLevel(s);
		if (level > 0) { g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, Ui.LEVEL[level]); Ui.text(g, "" + level, x + 3, y + 2, .75f, Ui.LEVEL[level], 0); }
		if (s.getCount() > 1) Ui.text(g, "" + s.getCount(), x + w - 2, y + h - 8, .8f, Ui.WHITE, 2);
	}

	private void equipment(GuiGraphicsExtractor g, int x, int y) {
		var p = minecraft.player;
		Ui.panel(g, x, y, 92, 116);
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x + 4, y + 14, x + 88, y + 112, 44, .0625f, mx, my, p);
		Ui.text(g, Ui.fit(p.getScoreboardName(), 84), x + 46, y + 4, .9f, Ui.WHITE, 1);
		int ay = y + 120;
		String[] label = {"CASCO", "CHALECO"};
		for (int i = 0; i < 2; i++) {
			slot(g, HEAD + i, x + i * 47, ay, 45, 40, 1.6f);
			if (stack(HEAD + i).isEmpty()) Ui.text(g, label[i], x + i * 47 + 22.5f, ay + 17, .7f, Ui.DIM, 1);
		}
		Ui.panel(g, x, ay + 44, 92, 40);
		Ui.text(g, "VIDA", x + 5, ay + 49, .7f, Ui.GRAY, 0); Ui.text(g, Math.round(p.getHealth() * 5) + " / " + Math.round(p.getMaxHealth() * 5), x + 87, ay + 48, .8f, Ui.WHITE, 2);
		g.fill(x + 5, ay + 57, x + 87, ay + 60, 0xFF10141A); g.fill(x + 5, ay + 57, x + 5 + Math.round(82 * Math.clamp(p.getHealth() / p.getMaxHealth(), 0, 1)), ay + 60, Ui.GREEN);
		Ui.text(g, "ARMADURA", x + 5, ay + 66, .7f, Ui.GRAY, 0); Ui.text(g, p.getArmorValue() * 5 + "%", x + 87, ay + 65, .8f, Ui.WHITE, 2);
		g.fill(x + 5, ay + 74, x + 87, ay + 77, 0xFF10141A); g.fill(x + 5, ay + 74, x + 5 + Math.round(82 * Math.min(1, p.getArmorValue() / 20f)), ay + 77, Ui.BLUE);

		List<Integer> guns = new ArrayList<>();
		for (int i = 0; i < 9; i++) if (stack(i).getItem() instanceof GunItem) guns.add(i);
		if (!guns.contains(gunSlot)) gunSlot = guns.contains(p.getInventory().getSelectedSlot()) ? p.getInventory().getSelectedSlot() : guns.isEmpty() ? -1 : guns.getFirst();
		int shown = Math.max(0, Math.min(guns.indexOf(gunSlot), guns.size() - 1) / 2 * 2);
		for (int i = 0; i < 2; i++) card(g, shown + i < guns.size() ? guns.get(shown + i) : -1, x + 96, y + i * 60);

		int bx = x + 96;
		for (int i = 0; i < 27; i++) slot(g, 9 + i, bx + i % 9 * 20, ay + i / 9 * 20, 20, 20, 1);
		for (int i = 0; i < 9; i++) {
			slot(g, i, bx + i * 20, ay + 64, 20, 20, 1);
			Ui.text(g, "" + (i + 1), bx + i * 20 + 2, ay + 65, .6f, i == p.getInventory().getSelectedSlot() ? Ui.GOLD : Ui.GRAY, 0);
		}
		details(g, bx + 184, ay, 128, 84);
	}

	private void card(GuiGraphicsExtractor g, int slot, int x, int y) {
		int w = 312, h = 56;
		if (slot < 0) { g.fill(x, y, x + w, y + h, 0x80161A21); g.outline(x, y, w, h, 0x603A424E); Ui.text(g, "Sin arma", x + w / 2f, y + 24, 1, Ui.DIM, 1); return; }
		ItemStack gun = stack(slot);
		GunItem item = (GunItem) gun.getItem();
		boolean hover = cell("tarjeta:" + item.stats.id(), x, y, w, h, () -> gunSlot = slot, slot);
		g.fillGradient(x, y, x + w, y + h, 0xE0262D37, 0xE0181D24);
		g.fillGradient(x + 1, y + 1, x + 70, y + h - 1, 0xF0566272, 0xF0363F4B);
		g.outline(x, y, w, h, slot == gunSlot ? Ui.GOLD : hover ? Ui.GRAY : Ui.LINE);
		if (!(dragging && press != null && press.slot() == slot)) Ui.icon(g, gun, x + 11, y + 4, 3.05f);
		Ui.text(g, Ui.fit(Ui.name(gun), 74), x + 74, y + 6, 1.05f, slot == gunSlot ? Ui.GOLD : Ui.WHITE, 0);
		Ui.text(g, GunItem.ammo(gun) + " / " + item.magSize(gun), x + 74, y + 18, .85f, Ui.GRAY, 0);
		Ui.stats(g, gun, x + 74, y + 32, 38);
		for (int i = 0; i < 5; i++) {
			int s = i;
			char c = GunItem.SLOTS.charAt(i);
			boolean ok = item.stats.slots().indexOf(c) >= 0;
			String id = GunItem.attachment(gun, c);
			int sx = x + 155 + i * 31, sy = y + 9;
			boolean over = cell("ranura:" + slot + ":" + c, sx, sy, 28, 28, ok && !id.isEmpty() ? () -> ClientPlayNetworking.send(new Net.Attach(slot, s, "")) : null);
			boolean fits = dragging && press != null && stack(press.slot()).getItem() instanceof AttachmentItem a && a.slot == c && ok;
			if (ok) Ui.tile(g, sx, sy, 28, 28, over, fits); else g.outline(sx, sy, 28, 28, 0x403A424E);
			if (!id.isEmpty()) { ItemStack a = new ItemStack(Armas.ITEMS.get(id)); Ui.icon(g, a, sx + 3, sy + 3, 1.4f); if (over) hovered = a; }
			else if (ok) Ui.text(g, "+", sx + 14, sy + 10, 1, Ui.DIM, 1);
			Ui.text(g, GunItem.slotName(c).toUpperCase(), sx + 14, sy + 32, .55f, ok ? Ui.GRAY : 0xFF3A424E, 1);
		}
	}

	/** Panel que explica lo que hay bajo el ratón; si no hay nada, cómo se usa la pantalla. */
	private void details(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Ui.panel(g, x, y, w, h);
		if (hovered.isEmpty()) {
			Ui.text(g, "CÓMO SE USA", x + 6, y + 6, .85f, Ui.GOLD, 0);
			String[] tips = {"Clic en un accesorio: ponerlo", "Clic en la ranura: quitarlo", "Arrastrar: mover o cambiar", "Arrastrar fuera o " + minecraft.options.keyDrop.getTranslatedKeyMessage().getString() + ": soltar"};
			for (int i = 0; i < tips.length; i++) Ui.text(g, tips[i], x + 6, y + 22 + i * 14, .85f, Ui.GRAY, 0);
			return;
		}
		Ui.text(g, Ui.fit(Ui.name(hovered), w - 12), x + 6, y + 6, 1, Ui.GOLD, 0);
		if (hovered.getItem() instanceof GunItem gun) {
			Ui.stats(g, hovered, x + 6, y + 24, 80);
			Ui.text(g, "Cargador " + gun.magSize(hovered) + " · " + Ui.name(new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()))), x + 6, y + 50, .8f, Ui.GRAY, 0);
		} else {
			g.pose().pushMatrix(); g.pose().translate(x + 6, y + 21); g.pose().scale(.85f, .85f);
			g.textWithWordWrap(font, Component.literal(describe(hovered)), 0, 0, (int) ((w - 12) / .85f), Ui.GRAY, false);
			g.pose().popMatrix();
		}
	}

	private String describe(ItemStack s) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		if (id.startsWith("ammo_")) return "Munición para " + Armas.GUNS.stream().filter(q -> q.stats.ammo().equals(id.substring(5))).limit(7).map(q -> Ui.name(new ItemStack(q))).collect(Collectors.joining(", ")) + "...";
		return switch (id) {
			case "reddot" -> "Mira de punto rojo. Limpia y rápida, para distancias cortas."; case "holo" -> "Mira holográfica con algo más de aumento.";
			case "x2" -> "Mira de 2 aumentos."; case "x4" -> "Mira de 4 aumentos, para media distancia."; case "x8" -> "Mira de 8 aumentos, para tiradores.";
			case "silencer" -> "Casi no se te oye disparar, pero el arma pierde algo de alcance."; case "compensator" -> "Reduce mucho el retroceso."; case "flashhider" -> "Reduce un poco el retroceso.";
			case "vertical" -> "Reduce el retroceso vertical."; case "angled" -> "Apuntas más rápido y el arma se desvía menos."; case "extmag" -> "Un tercio más de balas. Recarga algo más lenta."; case "quickmag" -> "Recarga un 30% más rápida."; case "tacstock" -> "Más estable al disparar.";
			case "venda" -> "Cura 25 de vida en 2,5 segundos. Llévala en la mano y mantén clic derecho."; case "botiquin" -> "Cura toda la vida en 6 segundos. Llévalo en la mano y mantén clic derecho.";
			default -> armor(s) ? "Armadura +" + PROTECTION[minecraft.player.getEquipmentSlotForItem(s) == EquipmentSlot.HEAD ? 0 : 1][Armas.armorLevel(s)] * 5 + "%. Clic para ponértelo, cambiarlo o quitártelo." : "";
		};
	}

	private void choose(GuiGraphicsExtractor g, int x, int y) {
		int cw = (W - 6 * 2) / 7;
		for (int i = 0; i < 7; i++) {
			String id = CLASSES[i][0];
			int cx = x + i * (cw + 2);
			boolean hover = cell("clase:" + id, cx, y, cw, 16, () -> cls = id), on = cls.equals(id);
			g.fill(cx, y, cx + cw, y + 16, on ? Ui.GOLD : hover ? Ui.TILE_HOVER : Ui.PANEL);
			Ui.text(g, CLASSES[i][1], cx + cw / 2f, y + 4, .9f, on ? 0xFF14171C : Ui.WHITE, 1);
		}
		var guns = Armas.GUNS.stream().filter(q -> q.stats.cls().equals(cls)).toList();
		boolean pistol = cls.equals("pistol");
		int cols = 5, gw = (W - (cols - 1) * 3) / cols, i = 0;
		for (GunItem gun : guns) {
			String id = gun.stats.id();
			int cx = x + i % cols * (gw + 3), cy = y + 20 + i / cols * 51;
			ItemStack s = Armas.loaded(gun);
			boolean on = id.equals(pistol ? sideGun : mainGun);
			boolean hover = cell("arma:" + id, cx, cy, gw, 48, () -> { if (pistol) sideGun = id; else mainGun = id; ClientPlayNetworking.send(new Net.Loadout(mainGun, sideGun)); });
			Ui.tile(g, cx, cy, gw, 48, hover, on);
			if (hover) Ui.stats(g, s, cx + 5, cy + 7, gw - 45); else Ui.icon(g, s, cx + gw / 2f - 18, cy - 1, 2.25f);
			Ui.text(g, Ui.name(s), cx + gw / 2f, cy + 37, .95f, on ? Ui.GOLD : Ui.WHITE, 1);
			i++;
		}
		String a = mainGun.isEmpty() ? "al azar" : Ui.name(new ItemStack(Armas.ITEMS.get(mainGun))), b = sideGun.isEmpty() ? "al azar" : Ui.name(new ItemStack(Armas.ITEMS.get(sideGun)));
		Ui.panel(g, x, y + H - 20 - 16, W, 16);
		Ui.text(g, "Principal: " + a, x + 6, y + H - 32, Ui.WHITE); Ui.text(g, "Pistola: " + b, x + 160, y + H - 32, Ui.WHITE);
	}
}
