# Evolución directa en la ficha

La evolución directa queda en la ficha de cada Digimon de la colección. Sigue usando `StorageRepository.evolveToSpecies` y `EvolutionPlanner` de la tarea 014. No hay un segundo cálculo de requisitos.

## Archivos modificados

- `app/src/main/java/com/github/nacabaro/vbhelper/screens/storageScreen/StorageDialog.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/storageScreen/StorageScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/DirectEvolutionScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/EvoSelectorScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/DevSelectorScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/navigation/AppNavigation.kt`
- `app/src/main/res/values/strings.xml`
- `docs/DIRECT_EVOLUTION.md` (el regreso ya no fuerza Home)
- `docs/DIRECT_EVOLUTION_UI.md`

## Punto de acceso

La colección es `StorageScreen`. Al pulsar un Digimon que no está de aventura se abre `StorageDialog`, su ficha.

La primera acción, a ancho completo, es **Evolución directa**. Debajo están **EVO** y **DEV**. En una fila secundaria, con botón delineado, están **Editar datos** y **NFC**.

Siguen disponibles marcar como activo, enviar de aventura, borrar y cerrar. Esas acciones ya existían.

El botón de Home de la tarea 014 también sigue ahí. No es el único acceso.

## Flujo de navegación

1. Colección → ficha.
2. **Evolución directa** cierra la ficha y abre `DirectEvolve?characterId=<id>`.
3. La pantalla salta la lista y muestra las ramas de ese ejemplar.
4. El usuario elige un destino y ve el resumen.
5. **Confirmar** llama a `evolveToSpecies`.
6. Si se guarda, `popBackStack` vuelve a la colección. La cuadrícula se actualiza porque lee el inventario en vivo.
7. Atrás, con un destino elegido, quita la selección. Atrás en las ramas vuelve a la colección, sin guardar.

Desde Home, sin `characterId`, el flujo anterior se conserva: primero se elige el Digimon y, al terminar, se vuelve a Home.

**EVO** abre `EvoSelect?characterId=<id>`. **DEV** abre `DevSelect?characterId=<id>`. **Editar datos** abre `EditDigimon/<id>?fromEvo=false`, así que no consume EVO. **NFC** sigue yendo a `Scan/{characterId}`.

## Componentes reutilizados

- `DirectEvolutionScreen` para ramas, resumen, bloqueo de requisitos inseguros y confirmación.
- `EvolutionPlanner.plan` y `StorageRepository.evolveToSpecies`. No se copió esa lógica.
- `EvoSelectorScreen` y `DevSelectorScreen`, que ahora aceptan un id opcional. Sin id siguen usando el Digimon activo, que es el comportamiento desde My Items.
- `TopBanner`, tarjetas y botones de Material 3 ya usados en esas pantallas.

## Integración con la tarea 014

La ficha solo navega. La transacción, el cambio de `charId`, el historial, el temporizador (VB 1 minuto, BE 0 minutos) y el filtro de la misma carta siguen en el repositorio.

EVO y DEV no se consumen en la evolución directa. Sus cantidades y su tienda no cambian. Si se pulsa EVO en la ficha, ese flujo sí sigue gastando un EVO después de un guardado correcto, igual que desde My Items.

## Validaciones

Las de `evolveToSpecies` se mantienen: la rama tiene que existir, el destino tiene que ser de la misma carta, hace falta el registro del dispositivo, no se acepta una especie ya usada por otro ejemplar, un requisito inseguro bloquea la confirmación y un fallo de guardado no deja la especie a medias.

**Confirmar** se desactiva mientras guarda. Si el ejemplar ya no está al abrir la pantalla, se muestra que falta. Si no hay ramas, se muestra el mensaje de la tarea 014. Cancelar es el botón atrás y no llama al guardado.

## Compilación

`gradlew.bat assembleDebug`

Resultado: `BUILD SUCCESSFUL` en 9s.

APK: `E:\Proyectos\vbhelper\app\build\outputs\apk\debug\app-debug.apk`

Ruta completa: `E:\Proyectos\vbhelper\app\build\outputs\apk\debug\app-debug.apk`

Tamaño: 83.651.443 bytes.

Fecha del archivo: 17 de diciembre de 2026, 14:58.

No se escribió en una pulsera.
