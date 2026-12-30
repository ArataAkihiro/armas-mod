package com.armas;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Una fila de armas_guns.json. El daño está en escala de 100 PV. */
public record GunStats(String id, String cls, String ammo, float damage, float interval, int mag, float speed, float reload,
		boolean auto, int pellets, float recoil, String slots, float head, float range, float spread) {
	public static List<GunStats> load() {
		try (var in = new InputStreamReader(GunStats.class.getResourceAsStream("/armas_guns.json"), StandardCharsets.UTF_8)) {
			return List.of(new Gson().fromJson(in, GunStats[].class));
		} catch (Exception e) {
			throw new IllegalStateException("No se pudo leer armas_guns.json", e);
		}
	}
}
