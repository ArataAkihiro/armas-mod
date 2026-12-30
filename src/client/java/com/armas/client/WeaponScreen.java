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

	public static boolean canChoose() { return GunClient.board.title().equals(Game.FFA_TITLE) || GunClient.board.title().equals(Game.DUEL_TITLE) || GunClient.board.title().equals(Game.LOBBY_TITLE); }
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
		if (to != null && (to.slot() >= 0 || to.key().startsWith("ranura:")) && target(to) >= 0) { clickSound(); move(from.slot(), target(to)); }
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

	/** Soltar sobre una ranura de accesorio cuenta como soltar sobre su arma. */
	private static int target(Cell c) { return c.key().startsWith("ranura:") ? c.key().charAt(7) - '0' : c.slot(); }
	private void move(int from, int to) {
		if (from == to) return;
		if (stack(from).getItem() instanceof AttachmentItem a && stack(to).getItem() instanceof GunItem) { attach(to, a); return; }
		if (from > 1 || to > 1 || from < 0 || to < 0) return; // cada cosa tiene su sitio: solo se intercambian las dos principales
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
		else if (s.getItem() instanceof HealItem || slot > 4 && slot < 9 && !s.isEmpty()) { minecraft.player.getInventory().setSelectedSlot(slot); onClose(); }
		else if (armor(s)) drop(slot); // quitarse una protección la deja en el suelo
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

	/** Casilla de una zona fija: si está vacía, dice qué va ahí. */
	private void slot(GuiGraphicsExtractor g, int slot, String empty, int x, int y, int w, int h, float scale, String key) {
		ItemStack s = stack(slot);
		boolean moving = dragging && press != null && press.slot() == slot;
		boolean hover = cell(key, x, y, w, h, () -> use(slot), slot);
		if (hover) hovered = s;
		int level = Armas.armorLevel(s);
		Ui.tile(g, x, y, w, h, hover, false);
		if (level > 0) g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, Ui.LEVEL[level]);
		if (s.isEmpty()) { Ui.text(g, empty, x + w / 2f, y + h / 2f - 3, .65f, Ui.GRAY, 1); return; }
		if (!moving) Ui.icon(g, s, x + (w - 16 * scale) / 2, y + (h - 16 * scale) / 2, scale);
		if (level > 0) Ui.text(g, "NIVEL " + level, x + 3, y + 3, .6f, Ui.LEVEL[level], 0);
		if (s.getCount() > 1 || slot < 9 && slot != 5) Ui.text(g, "" + s.getCount(), x + w - 3, y + h - 9, .9f, Ui.WHITE, 2);
	}
	private int count(String id) { int n = 0; for (int i = 0; i < 36; i++) if (stack(i).is(Armas.ITEMS.get(id))) n += stack(i).getCount(); return n; }
	private int find(String id) { for (int i = 0; i < 36; i++) if (stack(i).is(Armas.ITEMS.get(id))) return i; return -1; }
	private void title(GuiGraphicsExtractor g, String s, int x, int y) { Ui.text(g, s, x, y, .7f, Ui.GOLD, 0); }

	private static final String[][] PARTS = {{"reddot", "holo", "x2", "x4", "x8"}, {"silencer", "compensator", "flashhider"}, {"vertical", "angled"}, {"extmag", "quickmag"}, {"tacstock"}};
	private static final String[] AMMO = {"762", "556", "9", "45", "12", "300"};
	private int scroll;

	private void equipment(GuiGraphicsExtractor g, int x, int y) {
		var p = minecraft.player;
		// Izquierda: personaje, protección y curas
		Ui.panel(g, x, y, 86, 96);
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, x + 4, y + 12, x + 82, y + 94, 37, .0625f, mx, my, p);
		Ui.text(g, Ui.fit(p.getScoreboardName(), 80), x + 43, y + 4, .85f, Ui.WHITE, 1);
		title(g, "PROTECCIÓN", x, y + 100);
		slot(g, HEAD, "CASCO", x, y + 107, 42, 36, 1.5f, "zona:casco"); slot(g, CHEST, "CHALECO", x + 44, y + 107, 42, 36, 1.5f, "zona:chaleco");
		title(g, "CURAS", x, y + 148);
		slot(g, 3, "VENDAS", x, y + 155, 42, 30, 1.4f, "zona:venda"); slot(g, 4, "BOTIQUÍN", x + 44, y + 155, 42, 30, 1.4f, "zona:botiquin");
		for (int i = 0; i < 2; i++) Ui.text(g, "" + (4 + i), x + 3 + i * 44, y + 157, .6f, Ui.GOLD, 0);
		float hp = Math.clamp(p.getHealth() / p.getMaxHealth(), 0, 1);
		g.fill(x, y + 191, x + 86, y + 196, 0xFF10141A); g.fill(x, y + 191, x + Math.round(86 * hp), y + 196, Ui.GREEN);
		g.fill(x, y + 199, x + 86, y + 203, 0xFF10141A); g.fill(x, y + 199, x + Math.round(86 * Math.min(1, p.getArmorValue() / 20f)), y + 203, Ui.BLUE);

		// Centro: armas y munición
		if (gunSlot < 0 || gunSlot > 2 || !(stack(gunSlot).getItem() instanceof GunItem)) { gunSlot = -1; for (int i : new int[] {2, 1, 0, p.getInventory().getSelectedSlot()}) if (i < 3 && stack(i).getItem() instanceof GunItem) gunSlot = i; }
		String[] name = {"PRINCIPAL 1", "PRINCIPAL 2", "PISTOLA"};
		for (int i = 0; i < 3; i++) card(g, i, name[i], x + 90, y + i * 49);
		title(g, "MUNICIÓN", x + 90, y + 148);
		for (int i = 0; i < 6; i++) {
			String id = "ammo_" + AMMO[i];
			int cx = x + 90 + i * 36, cy = y + 155, n = count(id), at = find(id);
			boolean used = false;
			for (int k = 0; k < 3; k++) used |= stack(k).getItem() instanceof GunItem q && ("ammo_" + q.stats.ammo()).equals(id);
			ItemStack s = new ItemStack(Armas.ITEMS.get(id));
			if (cell("zona:" + id, cx, cy, 32, 24, null, at < 0 ? -1 : at) ) hovered = s;
			g.fill(cx, cy, cx + 32, cy + 24, n > 0 ? 0xE0323A45 : 0x80161A21); g.outline(cx, cy, 32, 24, used ? Ui.GOLD : Ui.LINE);
			Ui.icon(g, s, cx + 1, cy + 1, .8f);
			Ui.text(g, "" + n, cx + 30, cy + 5, .85f, n > 0 ? Ui.WHITE : used ? Ui.RED : Ui.DIM, 2);
			Ui.text(g, Ui.name(s).replace("Munición ", ""), cx + 16, cy + 17, .5f, Ui.GRAY, 1);
		}
		title(g, "CUERPO A CUERPO", x + 90, y + 183); title(g, "GRANADAS", x + 162, y + 183);
		slot(g, 5, "VACÍO", x + 90, y + 190, 66, 16, .9f, "zona:golpe");
		for (int i = 0; i < 3; i++) slot(g, 6 + i, "VACÍO", x + 162 + i * 47, y + 190, 46, 16, .9f, "zona:granada" + i);

		// Derecha: accesorios por tipo y lo que hay en el suelo
		int rx = x + 306;
		title(g, "ACCESORIOS", rx, y);
		ItemStack sel = stack(gunSlot);
		for (int r = 0; r < 5; r++) for (int i = 0; i < PARTS[r].length; i++) {
			String id = PARTS[r][i];
			int cx = rx + i * 20, cy = y + 8 + r * 20, n = count(id), at = find(id);
			boolean fits = n > 0 && sel.getItem() instanceof GunItem q && q.stats.slots().indexOf(GunItem.SLOTS.charAt(r)) >= 0;
			ItemStack s = new ItemStack(Armas.ITEMS.get(id));
			boolean hover = cell("obj:" + id, cx, cy, 19, 19, at < 0 ? null : () -> use(at), at);
			if (hover) hovered = s;
			if (n == 0) { g.outline(cx, cy, 19, 19, 0x803A424E); g.pose().pushMatrix(); Ui.icon(g, s, cx + 4, cy + 4, .7f); g.pose().popMatrix(); g.fill(cx + 1, cy + 1, cx + 18, cy + 18, 0xB0161A21); continue; }
			Ui.tile(g, cx, cy, 19, 19, hover, false); if (fits && !hover) g.outline(cx, cy, 19, 19, 0xA0F2A93B);
			if (!(dragging && press != null && press.slot() == at)) Ui.icon(g, s, cx + 1.5f, cy + 1.5f, 1);
			if (n > 1) Ui.text(g, "" + n, cx + 18, cy + 11, .7f, Ui.WHITE, 2);
		}
		for (int r = 1; r < 5; r++) Ui.text(g, GunItem.slotName(GunItem.SLOTS.charAt(r)), x + W, y + 14 + r * 20, .65f, Ui.DIM, 2);
		title(g, "EN EL SUELO", rx, y + 112);
		var ground = minecraft.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(4), e -> e.isAlive() && !e.getItem().has(Armas.LIVE) && e.distanceTo(p) < 4.2);
		ground.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p)));
		scroll = Math.clamp(scroll, 0, Math.max(0, ground.size() - 5));
		Ui.panel(g, rx, y + 119, 102, 85);
		if (ground.isEmpty()) Ui.text(g, "Nada cerca", rx + 51, y + 157, .8f, Ui.DIM, 1);
		for (int i = 0; i < Math.min(5, ground.size()); i++) {
			var e = ground.get(i + scroll);
			int cy = y + 120 + i * 17;
			boolean hover = cell("suelo:" + com.armas.Inv.id(e.getItem()), rx + 1, cy, 100, 16, () -> GunClient.take(e));
			if (hover) { hovered = e.getItem(); g.fill(rx + 1, cy, rx + 101, cy + 16, 0x60F2A93B); }
			g.fill(rx + 2, cy + 1, rx + 19, cy + 16, 0xE04A5564);
			Ui.icon(g, e.getItem(), rx + 3, cy + 1, .9f);
			Ui.text(g, Ui.fit(Ui.name(e.getItem()) + (e.getItem().getCount() > 1 ? " x" + e.getItem().getCount() : ""), 88), rx + 22, cy + 5, .85f, Ui.WHITE, 0);
		}
		if (!hovered.isEmpty() && !dragging) tooltip(g);
	}

	@Override public boolean mouseScrolled(double x, double y, double dx, double dy) { scroll -= (int) Math.signum(dy); return true; }

	private void card(GuiGraphicsExtractor g, int slot, String empty, int x, int y) {
		int w = 212, h = 46;
		ItemStack gun = stack(slot);
		if (!(gun.getItem() instanceof GunItem item)) { cell("arma" + (slot + 1), x, y, w, h, null, slot); g.fill(x, y, x + w, y + h, 0x80161A21); g.outline(x, y, w, h, 0x603A424E); Ui.text(g, empty, x + w / 2f, y + 19, .9f, Ui.DIM, 1); return; }
		boolean hover = cell("tarjeta:" + item.stats.id(), x, y, w, h, () -> gunSlot = slot, slot);
		if (hover) hovered = gun;
		g.fillGradient(x, y, x + w, y + h, 0xE0262D37, 0xE0181D24);
		g.fillGradient(x + 1, y + 1, x + 52, y + h - 1, 0xF0566272, 0xF0363F4B);
		g.outline(x, y, w, h, slot == gunSlot ? Ui.GOLD : hover ? Ui.GRAY : Ui.LINE);
		if (!(dragging && press != null && press.slot() == slot)) Ui.icon(g, gun, x + 6, y + 3, 2.5f);
		Ui.text(g, "" + (slot + 1), x + 3, y + 3, .7f, Ui.GOLD, 0);
		Ui.text(g, Ui.fit(Ui.name(gun), 90), x + 57, y + 4, 1, slot == gunSlot ? Ui.GOLD : Ui.WHITE, 0);
		Ui.text(g, GunItem.ammo(gun) + "/" + item.magSize(gun), x + w - 5, y + 5, .8f, Ui.GRAY, 2);
		for (int i = 0; i < 5; i++) {
			int s = i;
			char c = GunItem.SLOTS.charAt(i);
			boolean ok = item.stats.slots().indexOf(c) >= 0;
			String id = GunItem.attachment(gun, c);
			int sx = x + 57 + i * 31, sy = y + 15;
			boolean over = cell("ranura:" + slot + ":" + c, sx, sy, 22, 22, ok && !id.isEmpty() ? () -> ClientPlayNetworking.send(new Net.Attach(slot, s, "")) : null);
			boolean fits = dragging && press != null && stack(press.slot()).getItem() instanceof AttachmentItem a && a.slot == c && ok;
			if (ok) Ui.tile(g, sx, sy, 22, 22, over, fits); else g.outline(sx, sy, 22, 22, 0x403A424E);
			if (!id.isEmpty()) { ItemStack a = new ItemStack(Armas.ITEMS.get(id)); Ui.icon(g, a, sx + 2, sy + 2, 1.1f); if (over) hovered = a; }
			else if (ok) Ui.text(g, "+", sx + 11, sy + 7, 1, Ui.DIM, 1);
			Ui.text(g, GunItem.slotName(c), sx + 11, sy + 24, .55f, ok ? Ui.GRAY : 0xFF3A424E, 1);
		}
	}

	/** Explica lo que hay bajo el ratón, junto al ratón. */
	private void tooltip(GuiGraphicsExtractor g) {
		int w = 128, h = hovered.getItem() instanceof GunItem ? 50 : 46, x = mx + 12 + w > width ? mx - w - 8 : mx + 12, y = Math.clamp(my + 8, 2, Math.max(2, height - h - 2));
		g.fill(x, y, x + w, y + h, 0xF810141A); g.outline(x, y, w, h, Ui.GOLD);
		Ui.text(g, Ui.fit(Ui.name(hovered), w - 12), x + 6, y + 5, 1, Ui.GOLD, 0);
		if (hovered.getItem() instanceof GunItem gun) {
			Ui.stats(g, hovered, x + 6, y + 18, 80);
			Ui.text(g, "Cargador " + gun.magSize(hovered) + " · " + Ui.name(new ItemStack(Armas.ITEMS.get("ammo_" + gun.stats.ammo()))), x + 6, y + 41, .7f, Ui.GRAY, 0);
			return;
		}
		g.pose().pushMatrix(); g.pose().translate(x + 6, y + 17); g.pose().scale(.75f, .75f);
		g.textWithWordWrap(font, Component.literal(describe(hovered)), 0, 0, (int) ((w - 12) / .75f), Ui.GRAY, false);
		g.pose().popMatrix();
	}

	private String describe(ItemStack s) {
		String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		if (id.startsWith("ammo_")) return "Munición para " + Armas.GUNS.stream().filter(q -> q.stats.ammo().equals(id.substring(5))).limit(7).map(q -> Ui.name(new ItemStack(q))).collect(Collectors.joining(", ")) + "...";
		return switch (id) {
			case "reddot" -> "Mira de punto rojo. Limpia y rápida, para distancias cortas."; case "holo" -> "Mira holográfica con algo más de aumento.";
			case "x2" -> "Mira de 2 aumentos."; case "x4" -> "Mira de 4 aumentos, para media distancia."; case "x8" -> "Mira de 8 aumentos, para tiradores.";
			case "silencer" -> "Casi no se te oye disparar, pero el arma pierde algo de alcance."; case "compensator" -> "Reduce mucho el retroceso."; case "flashhider" -> "Reduce un poco el retroceso.";
			case "vertical" -> "Reduce el retroceso vertical."; case "angled" -> "Apuntas más rápido y el arma se desvía menos."; case "extmag" -> "Un tercio más de balas. Recarga algo más lenta."; case "quickmag" -> "Recarga un 30% más rápida."; case "tacstock" -> "Más estable al disparar.";
			case "granada" -> "Explota a los 2,4 segundos. Tecla G para lanzarla."; case "humo" -> "Cortina de humo durante 15 segundos. Tecla G."; case "aturdidora" -> "Ciega a quien la mira y frena a los zombies. Tecla G."; case "molotov" -> "Quema la zona donde cae. Tecla G.";
			case "cuchillo" -> "Golpe rápido con la V. Por la espalda hace el doble de daño."; case "sarten" -> "Golpea más fuerte y, guardada, para las balas que te llegan por la espalda.";
			case "venda" -> "Cura 25 de vida en 2,5 segundos. Tecla 4 y mantén clic derecho."; case "botiquin" -> "Cura toda la vida en 6 segundos. Tecla 5 y mantén clic derecho.";
			default -> armor(s) ? "Armadura +" + PROTECTION[minecraft.player.getEquipmentSlotForItem(s) == EquipmentSlot.HEAD ? 0 : 1][Armas.armorLevel(s)] * 5 + "%. Clic en lo que llevas para soltarlo." : "";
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
