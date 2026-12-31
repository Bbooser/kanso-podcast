# Beta cerrada · Kanso Podcast 0.4.31 (49)

Esta versión prepara la recogida de fallos. No constituye una certificación de estabilidad ni una publicación en Play Console.

## Entrega

- APK debug para continuar las pruebas locales con la misma firma de desarrollo.
- AAB/APK release solo con la clave de subida local. No se sustituye por una clave debug ni se genera otra clave de subida automáticamente.
- Una instalación debug y una distribución firmada por Google Play pueden tener certificados diferentes. Antes de cambiar de canal, exportar un respaldo desde Ajustes. No desinstalar una app con datos sin respaldarlos.
- Firebase, anuncios, pagos y sincronización entre dispositivos siguen fuera de esta beta.

## Reportar un fallo

1. Abrir Perfil → Ayuda y reportes después del fallo o de volver a abrir la app.
2. Describir qué se estaba haciendo, qué se esperaba y cómo repetirlo. Indicar si había Bluetooth, pantalla apagada o modo avión.
3. Tocar Actualizar datos y Ver reporte. Revisar también lo escrito por el usuario.
4. Compartir el texto usando el selector de Android, o guardar el .txt y entregarlo al equipo de pruebas.

Los últimos diez errores se guardan de forma privada en `noBackupFilesDir`; quedan fuera del respaldo automático de Android y del respaldo .kansobackup. No se envían automáticamente. Se incluyen versión original de cada evento, fecha, tipo de excepción, ubicaciones de código y códigos Media3. Se omiten mensajes de excepción, títulos, URLs, rutas de archivos y contenido de la biblioteca. La descripción manual sí se incluye tal como la escribe el usuario. Los registros técnicos se pueden borrar desde la misma pantalla.

El manejador de cierres conserva el comportamiento normal del manejador de Android. No garantiza detectar ANR, apagados, force-stop, cierres por falta de memoria ni todos los errores nativos. Ausencia de registros no equivale a ausencia de fallos.

## Firma de release

Copiar `keystore.properties.example` como `keystore.properties` en la raíz y completar los cuatro campos localmente. Alternativamente, configurar:

| Variable de entorno | Campo local |
|---|---|
| `KANSO_UPLOAD_STORE_FILE` | `storeFile` |
| `KANSO_UPLOAD_STORE_PASSWORD` | `storePassword` |
| `KANSO_UPLOAD_KEY_ALIAS` | `keyAlias` |
| `KANSO_UPLOAD_KEY_PASSWORD` | `keyPassword` |

Las variables no vacías tienen prioridad sobre el archivo local. En Windows usar barras `/` en `storeFile` dentro de Properties. El keystore debe permanecer fuera del repositorio. No pegar contraseñas en chats, comandos guardados ni documentación. `.gitignore` excluye keystore.properties, .jks y .keystore.

Con la clave disponible, ejecutar `./gradlew validateUploadSigning bundleRelease assembleRelease`. La validación comprueba presencia y ruta; las tareas de firma de Android validan alias y contraseñas. `preReleaseBuild` falla si faltan credenciales, para impedir entregar por accidente una release sin firma.

Salidas: `app/build/outputs/bundle/release/app-release.aab` y `app/build/outputs/apk/release/app-release.apk`. Verificar el APK con `apksigner verify --print-certs`. El AAB debe verificarse con `jarsigner -verify`; apksigner es para APK. La identidad del certificado de subida debe contrastarse con la de Play Console antes de publicar.

## Comprobaciones de aceptación

Registrar dispositivo, Android, versión, fecha y resultado real para cada fila. Las comprobaciones físicas siguientes están PENDIENTES; no se marcan aprobadas por compilar ni por las pruebas unitarias.

| Prueba | Resultado esperado | Estado físico |
|---|---|---|
| Actualizar desde 0.4.29 con firma compatible | Biblioteca, ajustes, descargas, cola y progreso conservados | Pendiente |
| Escuchar 1–2 h con pantalla apagada | Audio continuo y controles disponibles | Pendiente |
| Wi-Fi → datos → sin red → recuperar red | Estado comprensible; reintento conserva episodio, cola y posición guardada | Pendiente |
| Descargar, activar modo avión y reproducir | Audio local, incluidos los episodios añadidos a la cola antes de terminar la descarga | Pendiente |
| Cerrar/reabrir y recrear actividad | Cola y posición guardada; Atrás vuelve a la pantalla de origen del reproductor | Pendiente |
| Auriculares Bluetooth, desconectar, reconectar | Pausa al desconectar; no comienza a reproducir solo al reconectar | Pendiente |
| Interrupción de audio por otra app | Respeta el foco de audio y permite continuar | Pendiente |
| Archivar/borrar por reglas | Respeta favoritos, conservados y episodio actual | Pendiente |
| Widget, Android Auto y Chromecast | Transporte y continuidad probados en sus dispositivos reales | Pendiente |
| Reporte con/sin errores y sin red | Vista previa, exportación y borrado local funcionan | Pendiente |
| Arranque en frío con biblioteca grande | Se recuperan metadatos y portadas; registrar hitos de Ayuda y reportes y tiempo observado | Pendiente |
| Descargar al reproducir, Wi-Fi y datos | Una solicitud por episodio activo; solo Wi-Fi espera red sin consumo medido; no duplica archivos | Pendiente |
| Descargar al reproducir desactivado o con límites | No inicia nuevas solicitudes; archivo actual sigue reproduciéndose | Pendiente |

Empezar con un grupo reducido. Corregir los cierres, bloqueos de reproducción y pérdidas de datos antes de ampliar la prueba. Registrar como pendiente cualquier integración que no haya podido comprobarse en equipo real. El cumplimiento de requisitos de Play Console, la ficha, privacidad y declaraciones debe revisarse antes de subir una release; este documento no reemplaza esa revisión.
