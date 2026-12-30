package com.armas.client;

import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;

/** Dirección de internet de la partida: se captura del aviso de e4mc y se copia desde el menú de pausa. */
public final class Invite {
	private static final Pattern DOMAIN = Pattern.compile("[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.e4mc\\.link");
	private static volatile String address;

	public static String address() { return address; }
	static void clear() { address = null; }

	/** Devuelve el mensaje que debe salir en el chat. */
	public static Component onChat(Component message) {
		var m = DOMAIN.matcher(message.getString());
		if (!m.find()) return message;
		address = m.group();
		// El aviso original corta la conexión al hacer clic, así que se sustituye
		return Component.literal("Partida abierta por internet. Pulsa Esc y \"Copiar dirección\" para invitar: " + address);
	}

	static void register() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (!(screen instanceof PauseScreen) || mc.getSingleplayerServer() == null) return;
			Button b = Button.builder(label(), x -> {
				if (address == null) { x.setMessage(label()); return; }
				mc.keyboardHandler.setClipboard(address);
				x.setMessage(Component.literal("¡Copiada! Pásasela a tus amigos"));
			}).bounds(width / 2 - 130, 8, 260, 20).build();
			Screens.getWidgets(screen).add(b);
			if (ModeScreen.canOpen(mc)) Screens.getWidgets(screen).add(Button.builder(Component.literal("Cambiar de modo"), x -> mc.gui.setScreen(new ModeScreen())).bounds(width / 2 - 75, height - 28, 150, 20).build());
		});
	}

	private static Component label() { return Component.literal(address == null ? "Conectando a internet... (pulsa para comprobar)" : "Copiar dirección: " + address); }
}
