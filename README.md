# Kanso Podcast 0.4.31
Una experiencia de podcast serena: menos mantenimiento, más escucha.

App Android nativa en Kotlin + Jetpack Compose (Material 3), minSdk 26, targetSdk 36.

## Qué hace hoy
Cinco pestañas, con mini reproductor flotante (−30 s · reproducir · +30 s · cola):
- **Podcasts**: cuadrícula de portadas con carpetas (mantén presionado para mover o dejar de seguir), orden por título o recientes, Chromecast y búsqueda.
- **Playlists**: playlists inteligentes con reglas (podcasts, estado de escucha, descargados, duración, fecha de publicación, archivados). Cabecera con número de episodios y tiempo total, *Reproducir todo* y búsqueda. Se crean cuatro por defecto: En curso, Nuevos, Para un rato y Descargados.
- **Descubrir**: búsqueda por nombre o URL de RSS, categorías y tendencias de Apple Podcasts (México).
- **A continuación**: episodio actual y cola; desliza a la derecha cualquier episodio para añadirlo y arrastra ≡ para reordenar.
- **Perfil**: podcasts, días escuchados y minutos ahorrados; Estadísticas, Descargas, Archivos, Destacado, Marcadores, Historial y Ajustes.

Reproducción (Media3 / ExoPlayer en un `MediaLibraryService`):
- Saltos de 30 s hacia atrás y adelante en la app, la notificación, el widget y Android Auto.
- Velocidad 0.8×–3×, **recorte de silencios** y **refuerzo de voz**; el tiempo ahorrado se cuenta en las estadísticas.
- Temporizador (5–60 min o al terminar el episodio), marcadores en cualquier momento, historial de escucha.
- **Capítulos** (`podcast:chapters`) y **transcripciones** (`podcast:transcript`: VTT, SRT, JSON, HTML o texto) cuando el feed los incluye.
- **Chromecast** (receptor multimedia por defecto de Google) usando `media3-cast`; se inicializa solo al tocar el botón.
- Reanudación por episodio, restauración de la sesión, reproducción desde el archivo descargado si existe.

Además: descargas con el `DownloadManager` (solo Wi‑Fi opcional), automatización cada 6 h (feeds, descargas, borrado de escuchados), OPML, Android Auto, widget y tema claro/oscuro con paletas Tierra, Bosque, Océano y Ciruela.

## Arquitectura
- `data/db`: Room v2 (`podcasts`, `episodes` con estado, progreso, capítulos y transcripción, `queue`, `downloads`, `folders`, `playlists`, `bookmarks`, `listening_days`); migración automática 1→2.
- `data/KansoRepository`: fuente única de verdad (Flows); `LegacyMigration` importa una sola vez los datos de la versión 0.1.x guardados en SharedPreferences, sin borrarlos.
- `data/PodcastDirectory`: búsqueda en Apple Podcasts y lector RSS; `data/Opml`; `data/Downloads`; `data/AutomationWorker`.
- `playback/KansoPlaybackService`: autoridad de reproducción; guarda progreso, marca episodios terminados, persiste la cola y ejecuta el temporizador.
- `ui/`: una pantalla por archivo con su `ViewModel` (`PodcastsScreen`, `PlaylistsScreen`, `DiscoverScreen`, `UpNextScreen`, `ProfileScreen`, `PodcastDetailScreen`, `NowPlayingScreen`, `DownloadsScreen`, `SettingsScreen`), `PlayerConnection` (MediaController) y `Components`.
- `data/EpisodeExtras`: lectores de capítulos y transcripciones.
- Ajustes (apariencia, automatización) siguen en SharedPreferences.

## Aún no implementado
- Suscripción Kanso+ y anuncios.
- Sincronización entre dispositivos.

La suite de tests unitarios está implementada; se ejecuta con `./gradlew testDebugUnitTest` en un entorno con Android SDK configurado.

## Red
Se permite HTTP en claro (vía `res/xml/network_security_config.xml`) solo porque muchos feeds y audios de podcast siguen publicándose en `http://`; solo se confía en CAs del sistema.

## Compilar
JDK 17+ (probado con 21) y Android SDK 36: `./gradlew assembleDebug`.

## Novedades 0.4.31
- Arranque: la revisión de feeds usa hasta tres tareas simultáneas, conserva la programación existente al abrir la app y aplaza 30 s la primera ejecución de un trabajo periódico nuevo. La programación y la apertura de la caché de imágenes se preparan fuera del hilo de interfaz.
- Actualizaciones de feeds en una transacción: solo se insertan episodios nuevos y se actualizan metadatos que hayan cambiado. Una respuesta idéntica no vuelve a escribir los episodios ni su índice de búsqueda; conserva progreso, favoritos y archivado.
- Restauración de la cola con una sola consulta que une las URLs y duraciones actuales. Vista previa local del episodio, portada, posición y duración durante la conexión con MediaSession; si falta información, muestra «Recuperando reproducción» en lugar de controles vacíos.
- Las portadas reutilizan la caché existente y tienen una imagen provisional al cargar o fallar. Los reportes incluyen hitos del arranque del proceso para distinguir biblioteca, sesión y primera portada.
- Ajustes → Automatización → Descargar al reproducir (activado de forma predeterminada): solicita la copia al empezar la reproducción real, sin bloquear el audio ni descargar toda la cola en pausa. Reutiliza solicitudes y archivos existentes; respeta red sin consumo medido, máximo por podcast y presupuesto de almacenamiento. Los límites se estiman con 128 MB por audio desconocido y no son un tamaño máximo estricto.
- La copia usa DownloadManager en paralelo a la reproducción: puede duplicar la transferencia del episodio durante esa sesión. Un archivo completo queda disponible para la siguiente apertura o reintento; no se reproduce un archivo parcial. Desactivar la opción evita nuevas solicitudes, sin cancelar las que ya están en proceso.
- `versionName 0.4.31`, `versionCode 49`. La base de datos conserva el esquema 5; no se elimina ni reinicia la biblioteca.

## Novedades 0.4.30
- Perfil → Ayuda y reportes: vista previa, descripción manual, compartir mediante Android y guardar como .txt. No envía información automáticamente.
- Guarda localmente los últimos diez cierres Java/Kotlin y errores de audio, órdenes y restauración. Excluye mensajes de excepción, enlaces, títulos y biblioteca; los registros quedan fuera de los respaldos.
- Incluye versión, modelo, Android, conectividad, notificaciones, optimización de batería y estado genérico del reproductor. El reporte aclara que no detecta todos los bloqueos o cierres del sistema.
- Configuración de firma release por variables KANSO_UPLOAD_* o keystore.properties ignorado. Una release falla si falta la clave; no utiliza la firma debug como sustituto.
- [Guía de beta y pruebas físicas pendientes](docs/BETA.md), con instrucciones de reporte y firma. No se ha publicado en Play Console.
- `versionName 0.4.30`, `versionCode 48`.

## Novedades 0.4.29
- Tocar un episodio en A continuación o en la cola de Now Playing abre la ficha común: continuar/reproducir, siguiente, mover al final, quitar, descargar y marcar. Un botón de reproducción directa permanece en cada fila.
- Reproducir desde la cola conserva el progreso propio del episodio y no aplica la preferencia de reemplazar la cola. Si el episodio avanzó automáticamente mientras estaba abierta su ficha, conserva la posición en vivo.
- Las dos vistas de cola comparten el menú de ordenación, incluido mover al final y quitar con deshacer. Las acciones por episodio vuelven a localizar su ID al ejecutarse.
- La cola conserva la URL del audio; el servicio elige el archivo local al abrirlo. Una descarga terminada después de encolar se usa sin conexión, y una descarga borrada deja disponible la URL para la siguiente apertura. Los archivos parciales siguen excluidos.
- La pila de navegación se recupera cuando Android recrea la actividad. Las listas no sobrescriben su posición restaurada con una preferencia antigua.
- `versionName 0.4.29`, `versionCode 47`.
- Las pruebas físicas prolongadas con cambios de red, pantalla apagada y Bluetooth siguen pendientes.

## Novedades 0.4.28
- Búsqueda local por título, notas/descripción y nombre del podcast; las palabras pueden coincidir en campos distintos.
- Filtros de descargados, pendientes (no escuchados ni archivados) y duración. Las duraciones desconocidas se excluyen solo al elegir un rango.
- Consulta por páginas antes de aplicar el límite de 200 resultados visibles, para encontrar también coincidencias filtradas situadas más adelante en la biblioteca.
- Selección de resultados para añadir varios como siguientes o al final de la cola, conservando el orden de la lista.
- Descargas → Conservadas muestra las solicitudes marcadas para conservar.
- `versionName 0.4.28`, `versionCode 46`.

## Novedades 0.4.27
- Perfil → Actividad automática: hasta 200 acciones locales con fecha, episodio y motivo. Registra solicitudes automáticas, su resultado comprobado en Android, errores de feeds, archivados al terminar y borrados automáticos.
- Ficha del episodio → Conservar descarga: excluye su archivo del borrado por antigüedad, por límite de espacio y de Borrar escuchados. El episodio actual también se excluye de estas limpiezas.
- Descargas identifica los archivos conservados. Las eliminaciones manuales siguen disponibles con confirmación; borrar todas las descargas de un podcast advierte que incluye las conservadas.
- Las protecciones se incluyen en los respaldos .kansobackup. No se reconstruye actividad anterior a esta versión.
- Ajustes por podcast abre un Resumen de reglas generales y propias, con sus valores efectivos. Conservar el archivo no impide archivar el episodio.
- `versionName 0.4.27`, `versionCode 45`.

## Novedades 0.4.26
- Selección de descargas para reintentar las fallidas o cancelar las que siguen en proceso, con confirmación y resumen de resultados.
- La selección muestra los bytes reales de sus archivos locales, incluidos parciales. Cambiar filtros o búsqueda sale de la selección para evitar acciones sobre elementos ocultos.
- La cancelación por lotes vuelve a consultar el estado de cada solicitud y omite las terminadas o que ya no estén en proceso.
- La cola de Now Playing, accesible al deslizar hacia arriba, usa los mismos controles múltiples que A continuación: siguientes, al final, quitar y deshacer.
- Media3 mantiene activa la CPU mientras el reproductor la necesita, para la reproducción con pantalla apagada; el propio reproductor gestiona el bloqueo.
- `versionName 0.4.26`, `versionCode 44`.
- Las pruebas prolongadas de Bluetooth, llamadas y cortes reales de red siguen pendientes en dispositivo físico.

## Novedades 0.4.25
- Descargas y ficha de episodio comparten motivos concretos de fallo y espera: almacenamiento, Wi-Fi, pérdida de conexión, permiso del servidor, audio retirado y errores temporales.
- Reintento de fallidas visibles con confirmación del número de solicitudes y respeto a los filtros. Se vuelven a comprobar los estados para no reiniciar descargas activas ni archivos completos.
- Ajustes por podcast divididos en Escucha, Descargas y Organización. Descargas permite volver al ajuste general sin guardar una excepción involuntaria.
- Guarda la posición al cambiar manualmente de episodio y pausar durante una carga. Cerrar el controlador durante el arranque no sobrescribe una sesión que aún se está restaurando.
- Atrás cierra primero el reproductor incluso si la pantalla de origen tiene selección activa; los controles de esa pantalla quedan ocultos para accesibilidad mientras el reproductor está abierto.
- `versionName 0.4.25`, `versionCode 43`.
- Las pruebas físicas de llamadas, Bluetooth y escucha prolongada con pantalla apagada siguen pendientes; no se simulan con llamadas reales.

## Novedades 0.4.24
- Acciones directas en la selección múltiple de episodios: descargar, siguientes, añadir al final y marcar escuchados. El menú conserva las acciones de archivado.
- Ficha de episodio con estado y progreso de descarga, espera por Wi-Fi, cancelación y reintento; consulta en segundo plano mientras la ficha permanece abierta.
- Selección múltiple en A continuación: mover al principio de los siguientes, al final o quitar de la cola. Conserva el orden relativo y el episodio actual.
- Deshacer operaciones múltiples de cola y vaciado. Si la cola o el episodio actual cambian antes de deshacer, se conserva la reproducción vigente.
- `versionName 0.4.24`, `versionCode 42`.

## Novedades 0.4.23
- Botón de ancho completo «Seleccionar varios episodios», fijo al desplazar la lista y disponible también en archivados. Mantener pulsado un episodio inicia la selección múltiple.
- Atrás, la flecha del reproductor y deslizarlo hacia abajo cierran Now Playing y regresan a su pantalla de origen.
- La pantalla de origen permanece debajo del reproductor, conservando selección, filtros y posición de desplazamiento; ya no se sustituye por la biblioteca principal.
- `versionName 0.4.23`, `versionCode 41`.

## Novedades 0.4.22
- Reintentos de audio ante fallos transitorios de red y HTTP 408/429/500/502/503/504: hasta tres, con espera de 1, 2 y 4 segundos; ExoPlayer conserva la posición y la cola.
- Minirreproductor y Now Playing distinguen carga, reconexión, pausa y error. El botón permite pausar durante la carga y reintentar ante un error.
- Cola con episodio actual, siguiente y procedencia automática para los episodios añadidos por la automatización a partir de esta versión.
- Máximo acumulado por podcast para descargas automáticas (0 = sin límite), contando archivos guardados y solicitudes en proceso. No borra episodios para cumplir ese máximo.
- Reserva configurable de espacio libre (512 MB por defecto), además del límite total existente. Al planificar descargas se descuentan las pendientes y se estiman 128 MB por audio de tamaño desconocido; no es un límite estricto del tamaño real.
- Descargas y Ajustes explican cuándo esperan conexión/red sin consumo medido y muestran el resultado de la última revisión automática.
- `versionName 0.4.22`, `versionCode 40`.
- Quedan pendientes pruebas prolongadas de cortes reales de red, Bluetooth, pantalla apagada y modo avión en dispositivo físico.

## Novedades 0.4.21
- Biblioteca sin la tarjeta superior «Continuar escuchando»; se mantiene el minirreproductor.
- Restauración de cola en pausa sin abrir conexiones de audio al arrancar. Se recupera por ID de episodio para tolerar cambios de orden.
- Una sola consulta de archivos locales al restaurar o preparar lotes de la cola.
- Los episodios en cola comprueban el archivo descargado al abrir el audio, aunque la descarga terminase después de añadirlos.
- Consultas, cancelación, reintento y borrado de descargas fuera del hilo de interfaz. El diagnóstico de descargas también carga en segundo plano.
- Tocar una descarga abre el menú común: reproducir ahora, siguiente, al final de la cola y acciones del episodio.
- Las órdenes rápidas de reproducción descartan preparaciones anteriores para evitar reproducir el episodio equivocado. Pausar durante la carga cancela la intención de reproducir.
- `versionName 0.4.21`, `versionCode 39`.
- Pendientes las pruebas prolongadas con pantalla apagada, modo avión y cambios de red en dispositivo físico.

## Novedades 0.4.20

- Ajustes de reproducción: conservar la cola (predeterminado) o reemplazarla al reproducir otro episodio. Reanudar el actual siempre conserva la cola.
- Reemplazar ofrece Deshacer cuando la cola sigue sin modificaciones posteriores.
- A continuación: Guardar sesión y Mis sesiones, con nombres, carga como siguientes y eliminación confirmada. Guarda el actual y los siguientes, sin duplicar audios; omite episodios que ya no estén en la biblioteca.
- Sesiones incluidas en respaldos. Hasta 20 sesiones de 500 episodios; nombres duplicados no sobrescriben datos.
- Reglas automáticas por podcast: explicación explícita de General, siguientes y final; siguen sin interrumpir la reproducción.
- `versionName 0.4.20`, `versionCode 38`.

## Novedades 0.4.19

- Descargas accesible desde la cabecera de biblioteca y carpetas. Nueva carpeta y Chromecast pasan al menú Más opciones para simplificar la cabecera.
- Filtros activos explícitos y Limpiar filtros; mensajes vacíos sin duplicación por búsqueda combinada con descargas/archivados.
- Recupera posición al salir y volver a biblioteca, carpetas y episodios. Espera a que haya contenido antes de restaurar; al cambiar la búsqueda o filtros vuelve arriba.
- `versionName 0.4.19`, `versionCode 37`.

## Novedades 0.4.18

- Continuar escuchando en la biblioteca: último episodio en curso no archivado, con tiempo restante cuando el feed incluye duración.
- Búsqueda local por título y descripción dentro de cada podcast, combinable con descargados y archivados.
- Guarda búsqueda y filtros por podcast entre aperturas; el orden por podcast ya se conservaba.
- Las preferencias de vista se incluyen en los respaldos; pruebas de búsqueda y restauración de esas preferencias.
- `versionName 0.4.18`, `versionCode 36`.

## Novedades 0.4.17

- Buscar descargas por título o podcast, combinando palabras sin distinguir mayúsculas o acentos y manteniendo filtros de estado.
- Resumen de episodios siguientes y duración aproximada; indica cuándo hay episodios sin duración conocida.
- Deshacer acciones de cola por lotes si la cola no ha cambiado ni avanzó a otro episodio. Archivar/restaurar un lote ofrece Deshacer para recuperar el estado anterior.
- Pruebas de búsqueda y duración aproximada.
- `versionName 0.4.17`, `versionCode 35`.

## Novedades 0.4.16

- Filtro Solo descargados por podcast, basado en archivos verificados, también en la vista de archivados.
- Menú de selección múltiple: descargar, reproducir siguientes y añadir al final, además de marcar escuchados y archivar.
- Cola por lotes conserva el orden visible y evita duplicados; descargar un lote informa solicitudes y fallos.
- Descargas muestra MB/GB transferidos y totales, o indica tamaño desconocido.
- `versionName 0.4.16`, `versionCode 34`.

## Novedades 0.4.15

- Mensajes de preparación y carga distinguen archivo local, internet y Chromecast; se limpia el estado al fallar la preparación.
- Indicadores de descarga verificados en segundo plano, compartiendo una revisión de archivos y DownloadManager entre pantallas. Los archivos pendientes o borrados no se marcan offline.
- Descargas muestra archivo no disponible con reintento; carga inicial fuera del hilo de interfaz.
- Snackbar con confirmación y Deshacer al añadir o quitar de cola, poner siguiente y archivar desde la ficha. Deshacer no retira un episodio que ya empezó a reproducirse.
- Pruebas de mensajes de reproducción y disponibilidad real de archivos.
- `versionName 0.4.15`, `versionCode 33`.

## Novedades 0.4.14

- Resuelve el archivo local fuera del hilo de interfaz al reproducir y agregar episodios; reanudar/reintentar refresca la fuente si se completó una descarga.
- Reproducir una entrada ya en cola reemplaza su URL antigua por la fuente resuelta; restaurar la sesión también prefiere archivos locales disponibles.
- Menú con Reproducir ahora, Reproducir siguiente y Agregar al final de la cola. La selección múltiple en el detalle tiene una acción explícita.
- El gesto de cola se desactiva y reinicia en selección; fondo opaco para evitar texto superpuesto.
- Evita actualizaciones duplicadas de un feed mientras ya está cargando.
- Prueba de selección de fuente para descarga en proceso, completada y archivo eliminado.
- `versionName 0.4.14`, `versionCode 32`.

## Novedades 0.4.13

- Reproductor con controles desplazables cuando aumenta la letra o falta altura; filas de controles desplazables en anchos reducidos.
- Slider con etiqueta y posición legible para TalkBack; etiquetas de pulsación larga distinguen opciones de selección.
- Cabecera distingue pausa de reproducción y errores de respaldo se anuncian con live region.
- `versionName 0.4.13`, `versionCode 31`.

## Novedades 0.4.12

- Reintentar y eliminar descargas comparten exclusión mutua con las solicitudes nuevas; repetir un reintento no crea descargas huérfanas.
- Importación de respaldos limitada a 16 MiB descomprimidos antes de restaurar datos.
- Diferencia entre un respaldo guardado con fallo de limpieza y un respaldo que no se pudo crear.
- Pruebas de respaldo/restauración, ajustes de reproducción, reintentos repetidos y archivos excesivos.

## Novedades 0.4.11

- Guarda la sesión cada cinco segundos durante reproducción, además del progreso por episodio.
- Guarda la sesión activa antes de desmontar Chromecast y respeta ese reproductor al retirar la app de recientes.
- La restauración no reemplaza una cola que un controlador haya comenzado mientras se cargaba Room.

## Novedades 0.4.10

- Respaldos locales mediante selección de carpeta de Android, sin cuenta ni servidor.
- Programación diaria o semanal con WorkManager, ejecución manual y conservación de 3–5 copias.
- Subcarpeta Kanso Automatic Backups; verificación de lectura antes de rotar archivos automáticos. No se eliminan respaldos manuales.
- Fecha del último respaldo y mensajes de error. Restauración con la vista previa y opciones combinar/reemplazar existentes.
- También respalda los ajustes playback_options (saltos y apagado gradual).
- Android decide la hora de ejecución; el usuario debe seleccionar una carpeta y habilitar la frecuencia en Ajustes.
- `versionName 0.4.10`, `versionCode 28`.

## Novedades 0.4.9

- Tema opcional que sigue los cambios claro/oscuro del sistema.
- Saltos independientes en la app de 10, 15, 30 o 60 segundos; los controles externos conservan sus saltos actuales.
- Apagado gradual opcional en los últimos 10 segundos del temporizador por minutos; restaura el volumen al cancelar o finalizar.
- Compartir desde Now Playing incluye título, podcast, minuto y enlace al audio con `#t=segundos` (compatibilidad según la app receptora).
- Pruebas del cálculo de volumen y formato de enlaces compartidos.
- `versionName 0.4.9`, `versionCode 27`.

## Novedades 0.4.8

- Now Playing sigue el dedo al deslizar hacia abajo, revela la biblioteca y completa la salida animada.
- Los gestos cortos vuelven a su posición con un resorte; subir abre la cola con su hoja animada.
- Botones anterior, siguiente, saltos y play/pausa con efecto de pulsación; transición entre los iconos de play y pausa.
- `versionName 0.4.8`, `versionCode 26`.
- Sincronización e inicio de sesión pendientes de configurar un proyecto Firebase; los datos siguen siendo locales.

## Novedades 0.4.7

- Deslizar hacia abajo en Now Playing vuelve a la biblioteca sin detener la reproducción.
- Deslizar hacia arriba abre la cola del reproductor, incluso si antes se consultaron capítulos o transcripciones.
- Recorrido mínimo de 64 dp, cancelación de gestos y pistas visibles; botones alternativos para ambas acciones.
- Pruebas unitarias de dirección, recorrido mínimo, densidad y cancelación.
- `versionName 0.4.7`, `versionCode 25`.
- Pendiente validación en dispositivo: gestos junto al slider, bloqueo, Bluetooth y escucha offline.

## Novedades 0.4.6

- Acción Reproducir después en la ficha del episodio: lo coloca después del actual, sin interrumpirlo ni duplicarlo.
- Menú por episodio en A continuación: poner primero, subir, bajar o quitar sin arrastrar.
- Pruebas de colocación en cola vacía, episodios nuevos y movimientos desde el historial o el final de la cola.
- `versionName 0.4.6`, `versionCode 24`.

## Novedades 0.4.5

- Descargas con filtros Todas, Listas, En proceso y Fallidas, y resumen de episodios disponibles sin conexión.
- Solicitudes simultáneas de descarga del mismo episodio reutilizan la tarea activa.
- Avisos específicos de falta de espacio, espera de Wi-Fi y audio retirado o rechazado por el servidor.
- Reintentos con feedback y manejo de errores en la pantalla de descargas.
- Prueba de regresión para solicitudes concurrentes de descarga.
- `versionName 0.4.5`, `versionCode 23`.

## Novedades 0.4.4

- Toca una descarga completada para reproducirla o usa su botón para añadirla a la cola.
- Mensajes de recuperación si el archivo o los metadatos ya no están disponibles.
- Confirmación para vaciar los siguientes episodios sin quitar el actual; se distingue reproducción de pausa.
- Mantener pulsado abre la ficha con acciones rápidas, conservando selección múltiple en las vistas que la ofrecen.
- Se excluyen de reproducción local los archivos que DownloadManager aún está escribiendo o ha marcado como fallidos.
- Mensajes de audio no disponible, archivo eliminado y formato ilegible; Reintentar limpia el error anterior.
- `versionName 0.4.4`, `versionCode 22`.

## Novedades 0.4.3

- Mini reproductor con título en dos líneas y botón de reproducción de 48 dp; los saltos siguen disponibles en el reproductor completo.
- Conservación del estado guardable de cada pestaña (incluida la posición de las listas) al navegar.
- Botón Buscar visible en Descubrir, cancelación de búsquedas anteriores y opción Reintentar ante errores.
- Confirmación antes de eliminar descargas, con el título del episodio afectado.
- Controles de reproducción en listas con área táctil de 48 dp.
- `versionName 0.4.3`, `versionCode 21`.

## Novedades 0.4.2

- Versión de estabilización con `versionCode 20`.
- CI de GitHub para ejecutar tests unitarios y construir el APK debug en cada cambio.
- Documentación alineada con la cobertura real de tests y la arquitectura Room actual.

## Novedades 0.3.0

- **Importar/exportar** desde Pocket Casts, AntennaPod, Podcast Addict, Overcast y Apple Podcasts (OPML con carpetas, duplicados y esquemas `feed://`/`itpc://`), también compartiendo el archivo a Kanso. El respaldo de base de datos de AntennaPod trae además escuchados, progreso y favoritos.
- **Avisos de episodios nuevos** por podcast (canal "Episodios nuevos").
- **Ajustes por podcast:** velocidad, saltar intro y cierre, orden de episodios.
- **Estadísticas con gráficas:** últimos 7 días, por semana, tiempo ahorrado y podcasts más escuchados.
- **Almacenamiento:** espacio por podcast, límite en GB y "Borrar escuchados".
- **Tests y CI:** `./gradlew testDebugUnitTest` (Robolectric) y GitHub Actions que compila el APK debug.
