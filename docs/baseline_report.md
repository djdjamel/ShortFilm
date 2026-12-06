# Rapport de Baseline Technique — Short Film Maker (Phase 0)

Ce document consigne l'état technique mesuré du projet avant l'engagement des correctifs fonctionnels et plateformes (Phases 1 à 7).

---

## 1. Environnement de référence mesuré

| Paramètre | Valeur observée | Source |
| :--- | :--- | :--- |
| **Branche / Commit de base** | `chore/quality-baseline-ci` créée depuis `main` (`f14fd32`) | `git rev-parse --short HEAD` |
| **JDK d'exécution** | OpenJDK `21.0.10` (Android Studio JBR via `JAVA_HOME`) | `java -version` |
| **Gradle Wrapper** | `8.13` (`gradle-8.13-bin.zip`) | `gradle/wrapper/gradle-wrapper.properties` |
| **Android Gradle Plugin (AGP)** | `8.13.2` | `gradle/libs.versions.toml` |
| **Kotlin / KSP** | `2.1.20` / `2.1.20-2.0.0` | `gradle/libs.versions.toml` |
| **SDK Android** | `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35` (`:app`) | `app/build.gradle.kts` |
| **Portabilité `gradle.properties`** | Suppression de `org.gradle.java.home=C\:/Program Files/Android/Android Studio/jbr` | `gradle.properties` |

---

## 2. Résultats globaux des commandes Gradle de référence

| Étape | Commande | Statut | Durée | Tâches Gradle / Détails |
| :---: | :--- | :---: | :---: | :--- |
| **1** | `.\gradlew.bat clean --console=plain` | `BUILD SUCCESSFUL` (`exit 0`) | `45s` | `19 actionable tasks: 19 executed` |
| **2** | `.\gradlew.bat test --console=plain` | `BUILD SUCCESSFUL` (`exit 0`) | `3m 39s` | `695 actionable tasks: 240 executed, 449 from cache, 6 up-to-date` |
| **3** | `.\gradlew.bat assembleDebug --console=plain` | `BUILD SUCCESSFUL` (`exit 0`) | `37s` | `520 actionable tasks: 223 executed, 20 from cache, 277 up-to-date` ; APK : `162 248 181` octets (~154,7 Mio) |
| **4** | `.\gradlew.bat lintDebug --console=plain` | `BUILD SUCCESSFUL` (`exit 0`) | `4m 23s` | `664 actionable tasks: 191 executed, 15 from cache, 458 up-to-date` |

### Périmètre de compilation des 19 modules (`settings.gradle.kts`)
Les **19 modules** compilent avec succès sans erreur :
- **Application** : `:app`
- **Domaine & Données** : `:domain`, `:data`
- **Socle technique** : `:core:common`, `:core:designsystem`, `:core:database`, `:core:camera`
- **Moteur cinématographique** : `:engine:template`, `:engine:analyzer`, `:engine:timeline`, `:engine:effects`, `:engine:renderer`
- **Fonctionnalités UI** : `:feature:home`, `:feature:templates`, `:feature:project`, `:feature:guided-camera`, `:feature:editor`, `:feature:export`, `:feature:settings`

---

## 3. Résultats détaillés des tests unitaires (`./gradlew test`)

Sur les **14 rapports JUnit XML** générés (les bibliothèques Android exécutent `testDebugUnitTest` et `testReleaseUnitTest`), **100 % des tests passent** (**0 échec, 0 erreur, 0 ignoré**) :

| Module | Suite de tests | Variante(s) | Tests | Échecs | Erreurs | Ignorés |
| :--- | :--- | :--- | :---: | :---: | :---: | :---: |
| `:core:camera` | `AssistanceEvaluatorTest` | `debug` + `release` | `5` (×2 = `10`) | `0` | `0` | `0` |
| `:data` | `EntitlementStateTest` | `debug` + `release` | `2` (×2 = `4`) | `0` | `0` | `0` |
| `:engine:analyzer` | `MlKitSubjectFramingDetectorTest` | `debug` + `release` | `1` (×2 = `2`) | `0` | `0` | `0` |
| `:engine:analyzer` | `OptimalWindowSelectorTest` | `debug` + `release` | `2` (×2 = `4`) | `0` | `0` | `0` |
| `:engine:effects` | `CinemaLut3DGeneratorTest` | `debug` + `release` | `3` (×2 = `6`) | `0` | `0` | `0` |
| `:engine:template` | `BundledTemplatesCatalogTest` | `jvm` | `2` | `0` | `0` | `0` |
| `:engine:template` | `TemplateParserTest` | `jvm` | `4` | `0` | `0` | `0` |
| `:engine:timeline` | `SpeedCurveCalculatorTest` | `jvm` | `2` | `0` | `0` | `0` |
| `:engine:timeline` | `TimelineGeneratorTest` | `jvm` | `3` | `0` | `0` | `0` |
| **Total** | **9 classes uniques** | **14 rapports XML** | **24 uniques (37 exécutions)** | **`0`** | **`0`** | **`0`** |

> **Constat de couverture** : `:app`, `:core:database`, `:engine:renderer` et les 7 modules `:feature:*` ne disposent d'aucun test unitaire ou instrumenté à ce stade (couverts dans les Phases 1 à 7 du plan de remédiation).

---

## 4. Résultats Lint (`./gradlew lintDebug`)

- **Statut global** : **`0` erreur (`Error`/`Fatal`)**, **`59` avertissements (`Warning`)** sur les **15 modules Android** générant `lint-results-debug.xml` (`:domain`, `:core:common`, `:engine:template` et `:engine:timeline` étant des modules JVM purs).

| Module(s) | Total | Erreurs | Avertissements | Détail des IDs Lint |
| :--- | :---: | :---: | :---: | :--- |
| `:app` | `44` | `0` | `44` | `GradleDependency` (`27`), `NewerVersionAvailable` (`12`), `AndroidGradlePluginVersion` (`3`), `OldTargetApi` (`1`), `UnusedAttribute` (`1`) |
| `:data` | `2` | `0` | `2` | `GradleDependency` (`1` : `compileSdk=35`), `UseKtx` (`1` : `Bitmap.scale` dans `OfflineFirstProjectRepository.kt:237`) |
| 13 autres modules Android (`:core:camera`, `:core:database`, `:core:designsystem`, `:engine:analyzer`, `:engine:effects`, `:engine:renderer`, `:feature:*`) | `13` (`1` chacun) | `0` | `13` | `GradleDependency` (`13` : `compileSdkVersion` 35 < 36) |
| **Total (15 rapports)** | **`59`** | **`0`** | **`59`** | **`0` erreur / `59` warnings** |

### Classification des anomalies Lint & dépendances relevées (à traiter ultérieurement)

| Anomalie / ID Lint | Détail observé | Phase cible de remédiation |
| :--- | :--- | :--- |
| `OldTargetApi` | `targetSdk = 35` dans `app/build.gradle.kts:17` | **Phase 6** (cible API 36) |
| `GradleDependency` (`compileSdk`) | `compileSdk = 35` sur 15 modules Android (disponible : `36`) | **Phase 6** (passage cohérent à `compileSdk = 36`) |
| `GradleDependency` (`media3`) | `1.5.1` → `1.11.1` signalé par Lint (`libs.versions.toml:15`) | **Phase 6** (migration isolée Media3) |
| `GradleDependency` (`camerax`) | `1.4.2` → `1.7.0` signalé par Lint (`libs.versions.toml:14`) | **Phase 6** (migration isolée CameraX) |
| `GradleDependency` / `NewerVersionAvailable` (autres) | Gradle `8.13` → `8.14.8`, AGP `8.13.2` → `9.5.3`, Kotlin `2.1.20` → `2.5.0`, Hilt `2.56.2` → `2.61`, Compose BOM `2025.02.00` → `2026.12.00`, Room `2.7.1` → `2.8.5`, WorkManager `2.10.0` → `2.12.0`, Navigation `2.8.9` → `2.10.2`, Lifecycle `2.8.7` → `2.11.1`, Coroutines `1.10.1` → `1.11.0`, Serialization `1.8.0` → `1.13.0`, DataStore `1.1.3` → `1.3.0`, Activity Compose `1.10.1` → `1.13.0`, Core KTX `1.15.0` → `1.19.1`, Hilt Nav Compose `1.2.0` → `1.4.0`, Truth `1.4.4` → `1.4.5`, AndroidX JUnit `1.2.1` → `1.3.0` | **Phase 6** (évaluer selon compatibilité AGP/Kotlin API 36) |
| `UnusedAttribute` | `android:enableOnBackInvokedCallback="true"` (`AndroidManifest.xml:14`) effectif à partir d'API 33 (`minSdk = 29`) | **Phase 6** (audit manifeste Release) |
| `UseKtx` | `Bitmap.createScaledBitmap` au lieu de `Bitmap.scale` KTX (`OfflineFirstProjectRepository.kt:237`) | **Phase 1** (durcissement persistance prises) |

---

## 5. Anomalies de configuration Gradle résolues en Phase 0

1. **Portabilité multi-OS** : Retrait de `org.gradle.java.home=C\:/Program Files/Android/Android Studio/jbr` de `gradle.properties` (qui bloquait les builds Linux/CI) au profit de `JAVA_HOME` (et ajout de `~$*.docx` dans `.gitignore`).
