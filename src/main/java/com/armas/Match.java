package com.armas;

import java.util.List;

/** Ajustes de la partida que elige el anfitrión. Él y el servidor comparten programa, así que no hace falta enviarlos. */
public final class Match {
	/** Número de bots; -1, los que hagan falta según la gente que haya. */
	public static int bots = Integer.getInteger("armas.bots", -1);
	/** 0 fácil, 1 normal, 2 difícil, 3 experto. */
	public static int level = 1;
	/** 0 corta, 1 normal, 2 larga. */
	public static int length = 1;
	/** Las personas van juntas contra los bots. */
	public static boolean together = true;

	public static final List<String> LEVELS = List.of("Fácil", "Normal", "Difícil", "Experto"), LENGTHS = List.of("Corta", "Normal", "Larga");
	public static final int MAX = 15;

	public static boolean teams(String mode) { return List.of("duel", "sd", "flag", "dom").contains(mode); }
	/** Un objetivo de puntos o de tiempo, ajustado a la duración elegida. */
	public static int scale(int n) { return Math.max(1, Math.round(n * (length == 0 ? .5f : length == 2 ? 1.5f : 1))); }

	/** Bots para este modo con esas personas conectadas. */
	public static int want(String mode, int humans) {
		if (mode.equals("lobby") || humans == 0) return 0;
		if (bots >= 0) return Math.min(MAX, bots);
		int n = switch (mode) {
			case "duel", "sd", "flag", "dom" -> together ? 2 * Math.max(4, humans) - humans : Math.max(8, humans + humans % 2) - humans;
			case "royale" -> 12 - humans;
			case "ffa", "race", "prop" -> 7 - humans;
			default -> 0; // en zombies sois vosotros contra ellos
		};
		return Math.clamp(n, 0, MAX);
	}
}
