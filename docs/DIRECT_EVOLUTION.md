# Evolución directa

La evolución directa elige un Digimon del inventario, prepara los requisitos de una rama importada y cambia su especie. No usa EVO ni DEV, no consume objetos y no escribe en la pulsera.

No hay confirmación de que un Vital Bracelet o un BE acepten el resultado. Eso depende de una escritura y una lectura reales.

## Archivos

Creados:

- `app/src/main/java/com/github/nacabaro/vbhelper/screens/editor/DirectEvolutionScreen.kt`
- `docs/DIRECT_EVOLUTION.md`

Modificados:

- `app/src/main/java/com/github/nacabaro/vbhelper/source/StorageRepository.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/screens/homeScreens/HomeScreen.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/navigation/NavigationItems.kt`
- `app/src/main/java/com/github/nacabaro/vbhelper/navigation/AppNavigation.kt`
- `app/src/main/res/values/strings.xml`

EVO, DEV, `items.db`, `CardCharacter`, `PossibleTransformations` y `CardProgress` no se modifican.

## Flujo

1. En Home, el botón **Evolucionar** abre `DirectEvolve`.
2. La pantalla lista los Digimon de `UserCharacter`.
3. Al elegir uno, carga las evoluciones salientes de su `charId`.
4. Cada destino válido muestra sprite, nombre, etapa y atributo.
5. Al elegir un destino, la pantalla muestra el origen, el destino y los requisitos que van a cambiar.
6. **Confirmar** guarda todo en una transacción y vuelve a la pantalla anterior. Desde Home, esa pantalla es Home. Desde la ficha de la colección, es la colección.
7. Atrás, antes de confirmar, no guarda nada. Si hay un destino elegido, vuelve a las ramas. Si hay un Digimon elegido, vuelve a la lista.

El botón de Home también aparece cuando no hay un Digimon activo, para poder entrar a la lista. EVO y DEV siguen en My Items.

## Consulta de ramas

`CharacterDao.getOutgoingEvolutions` lee `PossibleTransformations` con `charaId` igual a la especie actual, `toCharaId` no nulo y el destino en la misma carta que el origen.

`EvolutionPlanner.matchesCard` deja solo las filas cuyo origen es la especie actual, cuya carta es la del Digimon y cuya marca DIM/BEM coincide con `Card.isBEm`.

No se crean ramas por `stage - 1`. Si el tipo de dispositivo no coincide con la carta, las ramas de esa carta se siguen mostrando y el temporizador usa el tipo guardado. Un aviso lo indica. Los destinos duplicados hacia la misma especie se muestran una sola vez.

## Cálculo de requisitos

El cálculo es `EvolutionPlanner.plan` con `applying = true`, el mismo que usa EVO.

Sube cada valor solo hasta el mínimo importado:

- Puntos vitales, si el requisito cabe en 0..65535.
- Trofeos de fase en VB, o PP de entrenamiento en BE, con la misma regla.
- Victorias y derrotas de fase, y el porcentaje, sin borrar derrotas. Los totales solo suben lo necesario para no quedar por debajo de la fase.
- En VB, los trofeos acumulados del registro auxiliar suben solo si ya existen y quedan por debajo de los trofeos de fase nuevos.

El temporizador no sale de `changeTimerHours`:

- `VBDevice` y `VitalWear`: 1 minuto.
- `BEDevice`: 0 minutos.

Los Digimon importados desde VitalWear se guardan como `BEDevice`, así que reciben 0 minutos.

El nivel de aventura es externo. No se inventa un valor y no se escribe `CardProgress`.

Si vitals, trofeos, batallas o porcentaje quedan en `UNAVAILABLE`, esa rama se bloquea y se explica. **Confirmar** permanece desactivado.

## Estadísticas que cambian

En el mismo `UserCharacter.id`:

- `charId`, al `CardCharacter.id` del destino.
- `vitalPoints`.
- `trophies`.
- `currentPhaseBattlesWon` y `currentPhaseBattlesLost`.
- `totalBattlesWon` y `totalBattlesLost`, solo si el plan necesita subirlos.
- `transformationCountdown`.

En VB, `VBCharacterData.totalTrophies` puede subir. `generation` no cambia.

No cambian edad, humor, heridas, actividad, pulso, tipo de dispositivo, estado activo, datos de entrenamiento BE, habilidades, efectos de objeto, versión de firmware, ni otros Digimon.

## Historial

Si la última fila de `TransformationHistory` de ese Digimon no es ya la especie destino, se añade una fila con esa especie y una fecha posterior a la última existente. Las filas anteriores se conservan. No se borra la dex. Si no había historial, se crea una fila para que Home pueda mostrar al Digimon.

## Validaciones

Dentro de la transacción, antes de escribir:

- El Digimon sigue existiendo.
- La carta y la rama saliente siguen existiendo y pasan `matchesCard`.
- El destino pertenece a esa misma carta.
- Existe el registro auxiliar que el escritor NFC va a pedir: BE si el tipo es `BEDevice`, VB en los demás casos.
- Ningún otro Digimon del inventario usa ya esa especie. La consulta NFC actual no distingue dos ejemplares de la misma especie.
- El plan no contiene un requisito `UNAVAILABLE`.
- `DigimonProgressRules.validate` acepta el borrador.

**Confirmar** se desactiva mientras la operación está en curso. Si algo falla, la transacción no deja una especie a medias y la pantalla muestra el error. Cancelar no llama a `evolveToSpecies`.

## Revisión estática

- La lista sale de `getAllCharacters` y el toque guarda solo el id elegido.
- Las ramas salen de `getOutgoingEvolutions` más `matchesCard`.
- El destino se vuelve a comprobar en la transacción.
- Los números salen de `EvolutionPlanner`, no de una segunda fórmula.
- `charId` cambia en el mismo ejemplar.
- El historial solo añade la especie nueva cuando hace falta.
- Los campos se escriben con `updateCharacter` y, en VB, `updateVBCharacterData`, dentro de `withTransaction`.
- Los errores de ausencia, rama inválida, registro auxiliar, especie repetida, requisito inseguro y SQL se muestran y no navegan a Home.
- Atrás no guarda.
- EVO y DEV no se consultan ni se consumen en este flujo.

## Limitaciones

- No se ha escrito ni leído una pulsera. La compatibilidad física no está confirmada.
- Home muestra el Digimon activo. Esta función no cambia cuál está activo, para no modificar otro ejemplar. Si se evoluciona el activo, Home lo muestra con la especie nueva.
- El nivel de aventura compartido no se ajusta, aunque la carta lo pida.
- Una rama insegura no se fuerza.
- El temporizador se sustituye por la regla de EVO. No se conserva el valor anterior.
- Dos ejemplares no pueden quedar en la misma especie por esta acción.

## Compilación

`gradlew.bat assembleDebug`

Resultado: `BUILD SUCCESSFUL` en 12s.

APK: `app/build/outputs/apk/debug/app-debug.apk`

Ruta completa: `E:\Proyectos\vbhelper\app\build\outputs\apk\debug\app-debug.apk`

Tamaño: 83.649.831 bytes.

Fecha del archivo: 17 de diciembre de 2026, 14:54.
