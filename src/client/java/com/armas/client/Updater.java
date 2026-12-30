package com.armas.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.Version;
import net.minecraft.client.Minecraft;

/** Mira si hay versión nueva y delega en el instalador: un jar en uso no se puede sustituir en Windows. */
public final class Updater {
	private static final String MANIFEST = System.getProperty("armas.manifest", "https://github.com/ArataAkihiro/armas-mod/releases/latest/download/manifest.json");
	private static final Path INSTALLER = FabricLoader.getInstance().getGameDir().resolve("ArmasInstalador.exe");
	private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(8)).build();
	static volatile String available;
	private static volatile JsonObject manifest;
	private static boolean started;

	static void check() {
		if (started || !Files.exists(INSTALLER)) return;
		started = true;
		CompletableFuture.runAsync(() -> {
			try { available = newer(); } catch (Exception e) { ArmasClient.LOG.info("No se han podido buscar actualizaciones: {}", e.toString()); }
		});
	}

	/** Versión publicada si es más nueva que esta; null si estamos al día. */
	public static String newer() throws Exception {
		// GitHub cachea "latest" un rato: una dirección única evita ver la versión anterior
		manifest = JsonParser.parseString(new String(get(MANIFEST + "?t=" + System.currentTimeMillis()), StandardCharsets.UTF_8)).getAsJsonObject();
		String latest = manifest.get("version").getAsString();
		Version mine = FabricLoader.getInstance().getModContainer("armas").orElseThrow().getMetadata().getVersion();
		return Version.parse(latest).compareTo(mine) > 0 ? latest : null;
	}

	private static byte[] get(String url) throws Exception {
		var r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofByteArray());
		if (r.statusCode() != 200) throw new IOException("respuesta " + r.statusCode());
		return r.body();
	}

	/** Baja el instalador más reciente, comprobando su huella; si no se puede, usa el que ya estaba. */
	public static Path installer() throws Exception {
		Path copy = Files.createTempDirectory("armas").resolve("ArmasInstalador.exe");
		try {
			JsonObject info = manifest.getAsJsonObject("installer");
			byte[] data = get(info.get("url").getAsString());
			String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(data));
			if (!sha.equals(info.get("sha512").getAsString())) throw new IOException("huella incorrecta");
			Files.write(copy, data);
		} catch (Exception e) {
			ArmasClient.LOG.warn("Se usa el instalador local", e);
			Files.copy(INSTALLER, copy, StandardCopyOption.REPLACE_EXISTING);
		}
		return copy;
	}

	static void run() {
		CompletableFuture.runAsync(() -> {
			try {
				new ProcessBuilder(installer().toString(), "--update", "--pid", Long.toString(ProcessHandle.current().pid()), "--dir", INSTALLER.getParent().toAbsolutePath().normalize().toString()).start();
				Minecraft.getInstance().execute(() -> Minecraft.getInstance().stop());
			} catch (Exception e) { ArmasClient.LOG.error("No se pudo abrir el instalador", e); }
		});
	}
}
