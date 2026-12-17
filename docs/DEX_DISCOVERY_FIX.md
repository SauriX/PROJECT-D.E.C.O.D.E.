# Registro de especies en la Dex

La Dex ya era el registro de especies descubiertas. Evolucionar e involucionar cambiaban el ejemplar y no escribían esa tabla. Ahora las tres operaciones registran la especie de destino en la misma transacción que guarda el ejemplar.

## Diagnóstico

`Dex.id` es la clave de `CardCharacter`, la especie del catálogo. No es `UserCharacter.id` ni el índice del reloj.

La pantalla de la Dex lee `CardCharacter` y hace `LEFT JOIN Dex`. Si no hay fila, la especie se muestra oculta. Una fila con `discoveredOn` la deja desbloqueada. El contador de cada Card cuenta filas de `Dex` unidas a las especies de esa Card.

La importación NFC ya insertaba una fila por cada etapa del historial, con `INSERT OR IGNORE` y la especie buscada por `charaIndex` y la Card local. La especie actual del ejemplar solo quedaba registrada si también aparecía en ese historial. VitalWear ya registraba la especie actual y cada etapa.

`evolveToSpecies`, `revertToPreviousSpecies` y el guardado de EVO cambiaban o preparaban el ejemplar sin llamar a `DexDao`. Por eso la especie de destino no aparecía. No se borraban descubrimientos anteriores: simplemente no se creaba el nuevo.

`CardProgress` es el avance compartido de la Card. No interviene en el desbloqueo de especies.

## Tablas, entidades y DAO

- `Dex`: `id` hacia `CardCharacter.id`, `discoveredOn`.
- `DexDao.insertCharacter`: alta usada por NFC, por índice y Card.
- `DexDao.insertDiscoveredSpecies`: alta directa por `CardCharacter.id`. También es `INSERT OR IGNORE`.
- `DexDao.getSingleCardProgress` y `getCardsWithProgress`: lectura de la pantalla.
- `StorageRepository.discoverSpecies`: escribe la fila dentro de la transacción de la operación.

No se añadió otra tabla. No se modifica `CardCharacter`, `PossibleTransformations` ni `items.db`.

## Cómo queda registrado un descubrimiento

`INSERT OR IGNORE` inserta la especie si todavía no está. Si ya está, no cambia `discoveredOn` y no crea otra fila. Repetir evolución e involución no duplica. Cambiar de especie no borra la fila anterior.

La fila representa la especie descubierta, no el ejemplar. Varios Digimon de la misma especie comparten un solo registro.

## Archivos modificados

- `app/src/main/java/com/github/nacabaro/vbhelper/daos/DexDao.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/source/StorageRepository.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/EvoSelectorScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/DigimonEditorScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/scanScreen/converters/FromNfcConverter.kt`
- `docs/DEX_DISCOVERY_FIX.md`

## Integración

Evolución directa, dentro de `evolveToSpecies`: registra la especie que se deja y la de destino, y después actualiza `UserCharacter.charId`.

DEV, dentro de `revertToPreviousSpecies`: registra la especie actual y la anterior antes de cambiar `charId`.

EVO no cambia la especie. Al guardar la preparación, `saveEditedProgress` recibe la especie elegida y, en esa misma transacción, registra la especie actual y la de destino. El editor antiguo hace lo mismo cuando guarda una preparación. Si el guardado se rechaza, no hay alta. Cancelar no llama al guardado.

Si la transacción falla, Room revierte el ejemplar y las filas nuevas de la Dex. No queda una especie cambiada sin su descubrimiento.

La importación DIM/BE ahora registra también la especie actual con el `CardCharacter.id` que ya había resuelto. El historial sigue registrándose como antes. Si esa especie ya estaba en el historial, `INSERT OR IGNORE` no la duplica. VitalWear no se modificó.

## Revisión de persistencia

No se ejecutó la aplicación ni se escribió en una pulsera. La revisión es sobre el SQL y las transacciones:

1. Importar registra la especie actual y cada etapa del historial que no sea el hueco 255.
2. Evolución directa inserta la especie de destino.
3. La especie anterior se inserta si faltaba y no se borra si ya estaba.
4. DEV inserta la especie a la que se vuelve y conserva la especie que se deja.
5. Una segunda evolución de la misma especie choca con la clave primaria y se ignora.
6. EVO registra el destino elegido solo después de un guardado aceptado.
7. DEV usa la misma alta dentro de su transacción.
8. `Dex` está en la base interna de Room. Cerrar la aplicación no la vacía. Esta corrección no borra filas existentes.
9. No se escribe `CardProgress`, `CardCharacter`, `PossibleTransformations` ni otros ejemplares.

## Limitaciones

La importación sigue sin poder registrar una etapa cuyo índice no exista en la Card importada. Eso ya ocurría con el historial.

EVO marca la especie de destino como descubierta aunque el ejemplar siga en la especie anterior hasta que evolucione de verdad. Es el destino que el usuario confirmó.

No se comprobó en un dispositivo que la pantalla de la Dex refresque al volver a ella. La consulta es un `Flow` de Room, así que un cambio confirmado vuelve a emitir.

## Compilación

`gradlew.bat assembleDebug`

Resultado: `BUILD SUCCESSFUL` en 8s.

APK: `E:\Proyectos\vbhelper\app\build\outputs\apk\debug\app-debug.apk`

Tamaño: 83.651.443 bytes.

Fecha del archivo: 17 de diciembre de 2026, 15:13.
