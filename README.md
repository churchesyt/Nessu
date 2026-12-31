<div align="center">

<a href="https://github.com/churchesyt/Nessu">
  <img src="./app/src/main/res/drawable-nodpi/komikku.png" alt="Logo de Nessu" width="160" height="160">
</a>

<h1>Nessu</h1>

Lector de manga y cómics para Android, basado en Komikku. Requiere **Android 8.0 o posterior**.

[Descargar Nessu Preview](https://github.com/churchesyt/Nessu/releases) · [Compilaciones](https://github.com/churchesyt/Nessu/actions/workflows/build_preview.yml)

</div>

![Capturas de la app](./.github/readme-images/screens.png)

## Funciones de Nessu

- **Doujin Tracker y progreso por serie.** Pausa las actualizaciones del tracker en una serie y reanúdalas para sincronizar lo leído.
- **Series fusionadas.** Elige qué capítulos se muestran, edita sus títulos y números, y usa rangos como `1-7` o `1.5-9.5`. El conteo de no leídos aplica la deduplicación del merge cuando está activa.
- **División por páginas.** Marca cortes con una vista previa en el lector. Cada parte conserva su propio progreso y número para el tracker. También puedes crear una serie independiente a partir de un capítulo.
- **Ajustes de imagen.** Cambia saturación, contraste, brillo y temperatura en vivo. Desde Android 13 también puedes ajustar gamma y nitidez. El lector guarda los valores para los próximos capítulos.
- **Scale2x y exportación.** Activa el reescalado en el filtro personalizado para intercambiar la página visible sin salir del capítulo. Puedes incluir imágenes de mayor resolución y usar **Guardar imagen con ajustes** para exportar una copia PNG con los efectos aplicados.
- **Traducciones CBZ.** Mantén pulsado un capítulo y toca el icono de carpeta. Puedes compartir el CBZ original con su nombre de descarga e importar una traducción, por ejemplo de Koharu. Ambas versiones comparten progreso y puedes alternar entre ellas.
- **Entradas locales.** En el menú de la biblioteca puedes crear una serie con sus datos, portada y varios CBZ.
- **Extensiones.** Oculta o restaura extensiones instaladas y disponibles en lote. Las comprobaciones de actualizaciones se hacen en segundo plano.
- **Errores de biblioteca.** Reintenta en una sola acción la actualización de todas las series fallidas.
- **Google Drive.** Sincroniza tu biblioteca y sube el último backup automático a una carpeta visible en Drive.

Nessu también incluye lectura en línea y sin conexión, categorías, fuentes locales y un lector configurable.

## Archivos CBZ importados

Las traducciones se guardan en `files/chapter_translations/` dentro del almacenamiento privado de Nessu. En Preview, la ruta habitual es `/data/user/0/app.komikku.beta/files/chapter_translations/`. El administrador de archivos normalmente no muestra esa carpeta.

Al importar, Nessu intenta borrar el CBZ seleccionado solo después de guardar su copia. Si el proveedor de archivos impide el borrado, la importación se conserva y Nessu muestra un aviso.

## Créditos y licencia

Basado en [Komikku](https://github.com/komikku-app/komikku), [Mihon](https://github.com/mihonapp/mihon) y [TachiyomiSY](https://github.com/jobobby04/TachiyomiSY). La app no aloja contenido.

Copyright 2015 Javier Tomás.

[Licencia Apache 2.0](LICENSE) · [Contribuir](CONTRIBUTING.md)
