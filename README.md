# Armas

Shooter para jugar con amigos sobre Minecraft Java 26.3 (Fabric): 48 armas, accesorios, miras y mapas propios.

## Instalar
1. Abre el launcher oficial de Minecraft al menos una vez y ciérralo.
2. Descarga [`ArmasInstalador.exe`](https://github.com/ArataAkihiro/armas-mod/releases/latest/download/ArmasInstalador.exe) y ábrelo. Windows avisará de "editor desconocido" porque no está firmado: *Más información > Ejecutar de todas formas*.
3. En el launcher, elige el perfil **Armas** y pulsa Jugar.

Se instala en `%APPDATA%\.armas`, separado de tus otros mundos y mods. Las actualizaciones se avisan en el menú.

## Jugar con amigos
Uno pulsa **Crear partida** y aparece en el lobby. Con **M**, el anfitrión elige el modo (todos contra todos, carrera de armas, zombies o battle royale) y todos pasan a él sin desconectarse. Con Esc sale el botón **Copiar dirección** (`….e4mc.link`): los demás entran con **Unirse a un amigo** y esa dirección. Todos necesitáis la misma versión.

Con **B** se abre el equipamiento: accesorios del arma y, en todos contra todos, elección de armas.

## Controles
Clic izquierdo dispara, clic derecho apunta, R recarga. En el inventario, clic con un accesorio sobre un arma lo monta; clic derecho con la mano vacía lo quita.

## Desarrollo
- `python tools/gen_assets.py`: regenera armas, modelos y textos. La tabla de armas está al principio.
- `gradlew build`: compila.
- `gradlew runClientGameTest -Pver`: prueba automática visible (`-Pcorta` para la versión corta).
- `python tools/release.py ArataAkihiro/armas-mod`: prepara `dist/` para publicar.

Proyecto de aficionados, sin relación con Mojang, Microsoft ni ningún fabricante o videojuego.
