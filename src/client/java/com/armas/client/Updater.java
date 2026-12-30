package com.armas.client;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.minecraft.client.Minecraft;

/** Mira si hay versión nueva y delega en el instalador: un jar en uso no se puede sustituir en Windows. */
final class Updater {
	private static final String MANIFEST = "https://github.com/ArataAkihiro/armas-mod/releases/latest/download/manifest.json";
	private static final Path INSTALLER = FabricLoader.getInstance().getGameDir().resolve("ArmasInstalador.exe");
	static volatile String available;
	private static boolean started;

	static void check() {
		if (started || !Files.exists(INSTALLER)) return;
		started = true;
		var http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(8)).build();
		http.sendAsync(HttpRequest.newBuilder(URI.create(MANIFEST)).timeout(Duration.ofSeconds(15)).build(), HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
			if (r.statusCode() != 200) return;
			try {
				String latest = JsonParser.parseString(r.body()).getAsJsonObject().get("version").getAsString();
				Version mine = FabricLoader.getInstance().getModContainer("armas").orElseThrow().getMetadata().getVersion();
				if (Version.parse(latest).compareTo(mine) > 0) available = latest;
			} catch (Exception e) { ArmasClient.LOG.warn("Manifiesto de actualización no válido", e); }
		}).exceptionally(e -> { ArmasClient.LOG.info("Sin conexión para buscar actualizaciones"); return null; });
	}

	static void run() {
		try {
			Path copy = Files.createTempDirectory("armas").resolve("ArmasInstalador.exe");
			Files.copy(INSTALLER, copy, StandardCopyOption.REPLACE_EXISTING);
			new ProcessBuilder(copy.toString(), "--update", "--pid", Long.toString(ProcessHandle.current().pid()), "--dir", INSTALLER.getParent().toAbsolutePath().normalize().toString()).start();
			Minecraft.getInstance().stop();
		} catch (IOException e) { ArmasClient.LOG.error("No se pudo abrir el instalador", e); }
	}
}
