# Generar el APK de depuración

Procedimiento comprobado el 17 de diciembre de 2026 en Windows 11, desde la raíz de este repositorio. El módulo que genera la aplicación es `:app`.

El APK resultante sigue llamándose VBHelper. El nombre DigimonLink no está aplicado en el manifiesto ni en Gradle.

| Dato | Valor en este proyecto |
|---|---|
| `applicationId` | `com.github.nacabaro.vbhelper` |
| `namespace` | `com.github.nacabaro.vbhelper` |
| `versionName` | `Alpha 0.6.5` |
| `versionCode` | `1` |
| `minSdk` | 28 |
| `compileSdk` / `targetSdk` | 37 |
| Actividad de arranque | `com.github.nacabaro.vbhelper.MainActivity` |

## Requisitos de software

Comprobado en esta máquina:

- JDK 17. La compilación usó Eclipse Temurin 17.0.16 (`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.16.8-hotspot`). El bytecode del módulo pide Java 11 (`sourceCompatibility`, `targetCompatibility` y `jvmTarget`), pero el Android Gradle Plugin 9.2.1 se ejecutó con el JDK 17.
- Android SDK en `C:\Users\julio\AppData\Local\Android\Sdk`.
- Android SDK Platform 37. No estaba instalada. Durante `assembleDebug` el plugin la descargó e instaló en `platforms\android-37.0`.
- Build-tools ya presentes, incluida la 36.0.0. No hizo falta instalar otra.
- Gradle Wrapper del repositorio: Gradle 9.6.1 (`gradle\wrapper\gradle-wrapper.properties`).
- Android Gradle Plugin 9.2.1 y Kotlin 2.4.0, ambos en `gradle\libs.versions.toml`. No se cambiaron.
- Red la primera vez. Hay que resolver Maven Central, Google Maven y JitPack. `vb-nfc-reader` es `0.2.0-SNAPSHOT` y `vb-dim-reader` es `2.1.0`.

`gradlew.bat --version` también imprime `Kotlin: 2.3.21`. Esa es la Kotlin embebida en Gradle 9.6.1, no la versión con la que se compila la aplicación.

## Configuración del entorno

`ANDROID_HOME` estaba vacío y no existía `local.properties`. Sin esa ruta el build no encuentra el SDK.

`local.properties` está en `.gitignore`. Hay que crearlo en cada clon. No se sube al repositorio.

En esta máquina el archivo quedó así:

```
sdk.dir=C\:\\Users\\julio\\AppData\\Local\\Android\\Sdk
```

En otra máquina, sustituye la ruta por la del SDK local. Las barras invertidas se escapan.

Comprobar el JDK:

```
java -version
```

Tiene que ser 17 o superior para ejecutar este Android Gradle Plugin. El wrapper usa `JAVA_HOME` si existe.

## APK Debug en Windows

Desde la raíz del repositorio, en PowerShell o cmd:

```
gradlew.bat --version
gradlew.bat assembleDebug
```

El primer comando, ejecutado aquí, descargó Gradle 9.6.1 e imprimió la versión. El segundo compiló `:app` y terminó con `BUILD SUCCESSFUL in 4m 5s`.

No uses `--offline` en un clon nuevo. Un intento previo con `--offline` falló en 22 segundos porque las dependencias aún no estaban en la caché. El `assembleDebug` con red, a continuación, fue el que generó el APK.

## APK Debug en Linux o macOS

El repositorio incluye `gradlew`. El comando equivalente es:

```
chmod +x gradlew
./gradlew --version
./gradlew assembleDebug
```

Esa forma no se ejecutó en esta sesión. Solo se verificó `gradlew.bat` en Windows. `local.properties` usa la misma clave `sdk.dir` con la ruta del SDK de esa máquina.

## Dónde está el APK

Ruta comprobada:

```
app\build\outputs\apk\debug\app-debug.apk
```

Resultado de esta compilación:

- Existe.
- Tamaño: 81 707 858 bytes (77,9 MiB).
- Fecha: 17 de diciembre de 2026, 12:56.
- Firma de depuración automática. `validateSigningDebug` pasó. No hay almacén de firma de producción configurado.

`aapt` del build-tools 36.0.0 leyó el paquete:

```
aapt dump badging app\build\outputs\apk\debug\app-debug.apk
```

Datos que devolvió:

- `package: name='com.github.nacabaro.vbhelper' versionCode='1' versionName='Alpha 0.6.5'`
- `compileSdkVersion='37'`
- `sdkVersion:'28'`
- `targetSdkVersion:'37'`
- `application-label:'VBHelper'`
- `launchable-activity: name='com.github.nacabaro.vbhelper.MainActivity'`
- ABIs: `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`

## Instalar con ADB

`adb` está en `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`. En esta sesión `adb devices` no mostró ningún dispositivo, así que no se instaló ni se abrió la aplicación.

Con un teléfono conectado, depuración USB autorizada y el APK ya generado:

```
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.github.nacabaro.vbhelper/.MainActivity
```

`-r` reinstala conservando los datos si el paquete ya está. La actividad es la que `aapt` marcó como lanzable.

## Desinstalar

```
adb uninstall com.github.nacabaro.vbhelper
```

Ese comando tampoco se ejecutó: no había dispositivo.

## Errores vistos en esta compilación

SDK no configurado. Si Gradle dice que no encuentra el SDK, crea `local.properties` como arriba. No hace falta exportar `ANDROID_HOME` si `sdk.dir` es correcto.

Falta Android SDK Platform 37. El `compileSdk` del proyecto es 37. El plugin puede instalarla solo si la licencia está aceptada y hay red. En esta ejecución lo hizo y dejó el mensaje `Installing Android SDK Platform 37.0`. Si se detiene pidiendo la plataforma, instálala desde Android Studio (SDK Platforms, API 37) y vuelve a lanzar `gradlew.bat assembleDebug`.

`assembleDebug --offline` en un entorno sin caché. Falla porque aún no están el plugin, las bibliotecas de AndroidX ni `vb-dim-reader`. Quita `--offline`.

Librerías nativas sin `strip`. Apareció este aviso y el build siguió:

```
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so, libdatastore_shared_counter.so.
```

No impidió generar el APK.

Aviso de `android.dependency.excludeLibraryComponentsFromConstraints`. El plugin lo repite al configurar `:app` y sugiere una propiedad en `gradle.properties`. No se cambió nada: la compilación terminó igual.

`BUILD SUCCESSFUL` junto con “Deprecated Gradle features were used”. Es un aviso de compatibilidad con Gradle 10. Esta tarea usa el wrapper 9.6.1 y no se actualizó.

## Debug y Release

Debug es lo que se generó. `gradlew.bat assembleDebug` produce `app-debug.apk`, con `debuggable` y la firma de depuración que crea el Android Gradle Plugin. Sirve para instalar en un dispositivo de prueba. No está ofuscado.

Release no se compiló. En `app\build.gradle.kts` el tipo `release` tiene `isMinifyEnabled = false` y no define `signingConfig`. No hay firma de producción en el repositorio, y esta tarea no debe añadirla. El comando sería `gradlew.bat assembleRelease`, pero no está verificado aquí. Sin una firma de release, ese APK no queda listo para publicar.

No se subió el APK a ningún sitio.
