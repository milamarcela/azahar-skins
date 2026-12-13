# Azahar con skins Delta / Manic (versión no oficial)

Fork personal de Azahar (emulador 3DS) que permite importar skins `.deltaskin` / `.manicskin` en Android.
**No es una versión oficial y no tiene relación con el proyecto Azahar.** No la uses para pedir soporte en el repositorio oficial.

## Qué hace
- Dibuja el fondo de la skin y coloca las dos pantallas donde la skin lo indica.
- Reemplaza los botones en pantalla por los de la skin: A/B/X/Y, cruceta, L/R/ZL/ZR, Start/Select, sticks.
- «Quick save» y «Quit» de la skin funcionan como botones.
- Configuración → Diseño → «Console skin (Delta / Manic)» para importar o quitar. Reiniciar el juego después.

No usados: botones de menú, captura y volumen de la skin; animaciones extra de Manic.

## Código añadido
- `display/skin/` — lectura del `info.json`, almacén de la skin y ajuste de las pantallas.
- `overlay/SkinOverlayBuilder.kt` — convierte los botones de la skin en controles del overlay.
- Cambios pequeños en `InputOverlay.kt`, `EmulationBackgroundView.kt`, ajustes y `NativeLibrary.kt`.

## Compilar (Android, arm64)
Requisitos: JDK 17, Android SDK con NDK 27.3.13750724 y CMake 3.31, Python 3, Git con submódulos.

```
git submodule update --init --recursive
cd src/android
gradlew assembleVanillaRelWithDebInfoLite -Pandroid.injected.build.abi=arm64-v8a
```

Notas de esta compilación: `compileSdkVersion` cambiado a `android-37.0`, `targetSdk` a 35 y
`android.suppressUnsupportedCompileSdk=37.0` en `gradle.properties`. El APK sale marcado como «test only»:
instálalo con `adb install -t`.

## Skins
Este repositorio **no incluye skins**. Descárgalas de sus autores (p. ej. deltastyles.com) y respeta su licencia.

## Licencia y origen
Basado en Azahar (GPL). Parte de la base es el prototipo de imágenes de fondo de `xuruiray/azahar`
(commit `ad383aeb`). Se mantienen la licencia y los avisos de copyright originales.
Código no enviado al proyecto oficial.
