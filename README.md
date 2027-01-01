# Armas

Shooter para jugar con amigos sobre Minecraft Java 26.3 (Fabric): 48 armas, accesorios, miras y mapas propios.

## Instalar
1. Abre el launcher oficial de Minecraft al menos una vez y ciérralo.
2. Descarga [`ArmasInstalador.exe`](https://github.com/ArataAkihiro/armas-mod/releases/latest/download/ArmasInstalador.exe) y ábrelo. Windows avisará de "editor desconocido" porque no está firmado: *Más información > Ejecutar de todas formas*.
3. En el launcher, elige el perfil **Armas** y pulsa Jugar.

Se instala en `%APPDATA%\.armas`, separado de tus otros mundos y mods. Las actualizaciones se avisan en el menú.

## Jugar con amigos
Uno pulsa **Crear partida** y aparece en el lobby. Con **N**, el anfitrión elige el modo (todos contra todos, duelo por equipos, carrera de armas, buscar y destruir, capturar la bandera, dominio, infectados, armas al azar, prop hunt, zombies, atraco o battle royale), el mapa de tiroteo, el tiempo que hace, los bots y su dificultad, y todos pasan a él sin desconectarse. Con Esc sale el botón **Copiar dirección** (`….e4mc.link`): los demás entran con **Unirse a un amigo** y esa dirección. Todos necesitáis la misma versión.

Con **E** o **B** se abre el equipo: personaje, armas con sus accesorios y mochila. En el lobby y en todos contra todos también se eligen ahí las armas.

## Controles
Clic izquierdo dispara, clic derecho apunta, R recarga. F coge o cambia lo que miras en el suelo. M abre el mapa y N, el selector de modos (anfitrión). Teclas 1 y 2: armas principales; 3: pistola; 4: vendas; 5: botiquines. Q y C te inclinan a los lados para asomarte. F también sube y baja de coches, motos y barcas. G lanza una granada, V golpea y X cambia el modo de disparo. Z te tumba y agacharse corriendo te desliza. Al acabar una partida, vota la siguiente con 1, 2 o 3. En battle royale saltas del avión con espacio. En prop hunt, la presa copia el bloque que mira con clic derecho, se fija con clic izquierdo, hace burlas con 1-6 y deja un señuelo con V; el cazador usa el escáner con F. La rueda del ratón señala un sitio a tu equipo. En buscar y destruir, mantén F para colocar o desactivar la bomba. En el atraco, mantén F para coger la tarjeta y para colocar y arreglar el taladro. F también abre y cierra puertas. L enciende la linterna y, otra vez, la visión nocturna. En zombies, agáchate junto a un compañero caído para reanimarlo. H oculta o muestra la ayuda de teclas. En el equipo, clic en un accesorio lo pone y clic en su ranura lo quita; también se puede arrastrar. Tab muestra los jugadores.

## Desarrollo
- `python tools/gen_assets.py`: regenera armas, modelos y textos. La tabla de armas está al principio.
- `python tools/gen_ui.py`: regenera botones y fondos (necesita Pillow).
- `python tools/gen_cards.py`: hace las tarjetas de los modos por objetivos.
- `python tools/gen_boss.py` y `python tools/gen_barrel.py`: texturas de los jefes y del barril explosivo.
- `python tools/process_sounds.py`: procesa las grabaciones reales (fuentes en [SONIDOS.md](SONIDOS.md)).
- `gradlew build`: compila.
- `gradlew runClientGameTest -Pver`: prueba automática visible (`-Pcorta` para la versión corta).
- `python tools/release.py ArataAkihiro/armas-mod`: prepara `dist/` para publicar.

Letra: Barlow, con licencia SIL OFL (incluida en el mod).

Proyecto de aficionados, sin relación con Mojang, Microsoft ni ningún fabricante o videojuego.
