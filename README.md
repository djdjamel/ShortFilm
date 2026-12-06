# Short Film Maker (Android)

Application Android native *local-first* combinant **tournage guidé intelligent** (CameraX + capteurs inertiels + ML Kit) et **montage cinématographique déterministe** (Media3 `Transformer`, 3D LUTs GPU et synchronisation audio/musicale).

- Spécification fonctionnelle d'origine : [description.md](description.md)
- Rapport de baseline technique (Phase 0) : [docs/baseline_report.md](docs/baseline_report.md)
- Licences des médias embarqués & audit Release (Phase 6) : [docs/media_licenses.md](docs/media_licenses.md)
- Rapport de qualification finale (Phase 7) : [docs/qualification_report.md](docs/qualification_report.md)
- Modèle produit : **Application 100 % gratuite** (tous les templates, packs, 6 LUTs 3D, Multi-Version 16:9 + 9:16 et export 4K selon capacité matérielle).

---

## Architecture multi-modules (19 modules)

| Couche | Modules Gradle (`settings.gradle.kts`) | Rôle |
| :--- | :--- | :--- |
| **Application** | `:app` | Point d'entrée, Hilt `@HiltAndroidApp`, navigation Compose globale, templates/packs & assets audio |
| **Domaine & Données** | `:domain`, `:data` | Modèles métiers, interfaces de dépôts, implémentations Room/DataStore offline-first, sync templates & `WorkManager` |
| **Socle technique** | `:core:common`, `:core:designsystem`, `:core:database`, `:core:camera` | Utilitaires Coroutines/`AppResult`, thème & composants Compose, Room/DataStore, CameraX + `DeviceCapabilityManager` + assistance Niveaux 2 & 3 |
| **Moteur cinématographique** | `:engine:template`, `:engine:analyzer`, `:engine:timeline`, `:engine:effects`, `:engine:renderer` | Parseur/validateur JSON, sélection déterministe de fenêtres & ML Kit, génération `FilmTimeline` + *Speed Curves*, 3D LUTs/effets GL, `FilmRenderForegroundService` & `Media3` |
| **Fonctionnalités UI** | `:feature:home`, `:feature:templates`, `:feature:project`, `:feature:guided-camera`, `:feature:editor`, `:feature:export`, `:feature:settings` | Écrans Jetpack Compose Material 3 par parcours utilisateur |

---

## Prérequis & Configuration locale

- **JDK** : **JDK 21** (ex. Android Studio JBR ou Eclipse Temurin 21).  
  > `gradle.properties` ne fixe pas `org.gradle.java.home` afin de rester portable entre Windows et Linux CI.  
  > Sous Windows, définissez `JAVA_HOME` vers le JBR Android Studio ou ajoutez `org.gradle.java.home=C\:/Program Files/Android/Android Studio/jbr` dans votre fichier personnel `%USERPROFILE%\.gradle\gradle.properties`.
- **Android SDK** : Android 16 (**`compileSdk = 36`** sur `:app` et les 14 modules bibliothèques Android, **`minSdk = 29`**, **`targetSdk = 36`** exclusivement sur `:app`) configurée via `local.properties` (`sdk.dir=...`) ou `ANDROID_HOME`.
- **Dépendances clés & outils de build** : Gradle Wrapper `8.13`, AGP `8.13.2`, Kotlin `2.1.20`, **Media3 `1.11.1`**, **CameraX `1.7.0`**.

---

## Commandes Gradle principales

### Windows (PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# Nettoyage complet
.\gradlew.bat clean --console=plain

# Tous les tests unitaires JVM (tous modules)
.\gradlew.bat test --console=plain

# Analyse Android Lint (debug)
.\gradlew.bat lintDebug --console=plain

# Construction de l'APK Debug et Release (R8 activé)
.\gradlew.bat assembleDebug assembleRelease --console=plain
```

### Linux / macOS
```bash
./gradlew clean --console=plain
./gradlew test --console=plain
./gradlew lintDebug --console=plain
./gradlew assembleDebug assembleRelease --console=plain
```

---

## CI GitHub Actions

Le workflow [.github/workflows/android-ci.yml](.github/workflows/android-ci.yml) s'exécute automatiquement sur chaque `push` (`main`, `chore/**`, `fix/**`, `feat/**`, `test/**`) et chaque `pull_request` vers `main` :
1. Configuration JDK 21 (Temurin) et cache Gradle.
2. Exécution de `./gradlew test`, `./gradlew lintDebug` et `./gradlew assembleDebug`.
3. Publication des rapports JUnit/Lint (`test-and-lint-reports`) et de l'APK (`shortfilm-debug-apk`) en artefacts CI.

---

## Procédure de test sur appareil physique (Wireless ADB)

1. Activer **Débogage USB** et **Débogage sans fil** sur le smartphone (ex. Xiaomi 13 Ultra).
2. Connecter l'appareil et installer l'APK debug :
   ```powershell
   adb connect <IP>:<PORT>
   .\gradlew.bat :app:assembleDebug
   adb -s <IP>:<PORT> install -r app\build\outputs\apk\debug\app-debug.apk
   ```
3. Surveiller les logs temps réel (`FilmRender`, `Media3`, `CameraX`, `MLKit`) :
   ```powershell
   adb -s <IP>:<PORT> logcat -s AndroidRuntime:E Transformer:W FilmRender:D
   ```
