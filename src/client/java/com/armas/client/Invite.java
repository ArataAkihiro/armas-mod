package com.armas.client;

import java.util.regex.Pattern;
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
}
