package com.armas.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;

/** Unirse a un amigo: pegar la dirección y entrar. */
public class JoinScreen extends UiScreen {
	private final Screen parent;
	private EditBox box;
	private String error = "";

	public JoinScreen(Screen parent) { super("Unirse"); this.parent = parent; }

	@Override
	protected void init() {
		String before = box == null ? Prefs.me.address : box.getValue();
		box = new EditBox(font, width / 2 - 130, height / 2 - 14, 200, 20, Component.literal("Dirección"));
		box.setMaxLength(120);
		box.setHint(Component.literal("ejemplo.uk.e4mc.link"));
		// Si acabas de copiar la dirección que te han pasado, ya sale puesta
		String clip = clipboard();
		box.setValue(before.isEmpty() && clip.endsWith(".e4mc.link") ? clip : before);
		addRenderableWidget(box);
		setInitialFocus(box);
	}

	private String clipboard() { String s = minecraft.keyboardHandler.getClipboard(); return s == null || s.length() > 120 ? "" : s.strip(); }

	private void join() {
		String a = box.getValue().strip();
		if (a.isEmpty() || !ServerAddress.isValidAddress(a)) { error = "Esa dirección no es válida. Pídesela al anfitrión (Esc → Copiar dirección)."; return; }
		connect(this, a);
	}
	/** Recuerda la dirección para poder volver si se corta. */
	static void connect(Screen from, String a) {
		var minecraft = net.minecraft.client.Minecraft.getInstance();
		Prefs.me.address = a; Prefs.save();
		ConnectScreen.startConnecting(from, minecraft, ServerAddress.parseString(a), new ServerData("Partida", a, ServerData.Type.OTHER), false, null);
	}

	@Override public void onClose() { minecraft.gui.setScreen(parent); }
	@Override public boolean keyPressed(KeyEvent e) {
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN) { join(); return true; }
		return super.keyPressed(e);
	}
	@Override public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) { MenuScreen.backdrop(g, width, height, .45f); }

	@Override
	protected void draw(GuiGraphicsExtractor g, float delta) {
		int x = width / 2 - 146, y = height / 2 - 72;
		Ui.panel(g, x, y, 292, 138); g.fill(x, y, x + 292, y + 2, Ui.GOLD);
		Ui.text(g, "UNIRSE A UN AMIGO", x + 16, y + 14, 1.5f, Ui.WHITE, 0);
		Ui.text(g, "Pega la dirección que te ha pasado el anfitrión.", x + 16, y + 34, .9f, Ui.GRAY, 0);
		button(g, "unirse:pegar", x + 220, y + 58, 56, 20, "PEGAR", false, () -> box.setValue(clipboard()));
		button(g, "unirse:entrar", x + 16, y + 86, 260, 20, "ENTRAR", true, this::join);
		button(g, "unirse:volver", x + 16, y + 112, 127, 16, "Volver", false, this::onClose);
		button(g, "unirse:lan", x + 149, y + 112, 127, 16, "Partidas en mi red", false, () -> minecraft.gui.setScreen(new JoinMultiplayerScreen(this)));
		if (!error.isEmpty()) Ui.text(g, error, width / 2f, y + 144, .9f, Ui.RED, 1);
	}
}
