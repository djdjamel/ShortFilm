# **Conception fonctionnelle et technique — Short Film Maker**



Architecture proposée – Android

Tournage guidé

Qualité cinéma + réseaux sociaux



Je propose de concevoir **Short Film Maker** comme une application Android native dont la mission est de transformer le smartphone en véritable outil de réalisation de mini-films.

Ton choix du mode *Guided* est particulièrement intéressant : contrairement à un éditeur vidéo classique, l'application accompagne l'utilisateur avant même qu'il commence à filmer.

Elle ne lui demande pas simplement de sélectionner des vidéos. Elle lui explique comment réaliser les plans nécessaires, l'accompagne pendant le tournage, puis construit automatiquement un film cohérent.

Je vais organiser la conception autour de six éléments :

1. Vision du produit et expérience utilisateur.
2. Bibliothèque et système de templates.
3. Fonctionnement du tournage guidé.
4. Moteur de montage et qualité cinématographique.
5. Architecture technique Android.
6. Plan de développement et priorités.

# **1. Vision générale du produit**

## **1.1. Positionnement**

[5000+ Travel Reels, Faceless Reels, Instagram Reels, Travel Videos, Faceless Videos, Master Resell Rights, MRR PLR, DFY Reels - Etsy](https://images.openai.com/static-rsc-4/dfpHgqzUeXEuXJqQf2VB0xNQ-3qJAq30-Wl5KTtOPbDjEBCmkc1xz8R_VmgY3VUYQeaoYXl1E2kBn_MsZ5pwBMxAmlMAKRdl7U92ExrPoDQNOmCrNQmB2N_uL9_9X5M_RW_Hh8CGwbCZoy0tBDvY5cwwfgkkvZ7suK6y8Hoacx4?purpose=inline)

[Watch this La Jetée-inspired fashion film by Melanie + Ramon | Wallpaper\*](https://images.openai.com/static-rsc-4/TU9HiC0mSrS2Ya_XWYRnf9W0WcJOkYanA2WmNIC4wNVBjcRlxwKzN99CBRQa-hkBxYzVtbGFGX_F4wQtPiscBKw18bw0hJNAgswoLJnXY23oocDJA6Q95oYPsShvNfW-frEmPOSUTrjsoUw-0DmZSZhukf2vA995Y2-dzBF3V8I?purpose=inline)

[Panda Express: Sizzling Shrimp LTO • Ads of the World™ | Part of The Clio Network](https://images.openai.com/static-rsc-4/S_MFmt0wPN1C6VQgQ089QJU8NaSOj0A2jgUF9REZ9BCh5Ukn0UYiCWM9stw2Pywb2Cde0duWb0xAvX1iJpDgWKFAqcKnUdBId02lUS-TzOpRj0ivBpkgJmz0GPOwzVGqRVGiiuBYyDFGKOZnUPqt5ceLPGoaFUsOoYFThrmius4?purpose=inline)

15

# **Short Film Maker**

**Your story. Your shots. Your film.**

Une application qui guide la réalisation et automatise le montage pour obtenir un mini-film de qualité professionnelle.

Le produit doit satisfaire deux types d'utilisateurs :

| Utilisateur         | Besoin                                                                |
| ------------------- | --------------------------------------------------------------------- |
| Débutant            | Obtenir un beau film sans connaître les techniques vidéo              |
| Créateur de contenu | Contrôler les prises de vue et obtenir un rendu visuel plus travaillé |

Je recommande deux niveaux d'expérience :

- **Quick Cinema** : l'utilisateur suit les instructions et obtient automatiquement son film.
- **Creator Mode** : l'utilisateur conserve davantage de contrôle sur les plans, les paramètres de montage, les effets et les transitions.

Les deux modes utilisent le même moteur de templates.

## **1.2. Principes fondamentaux**

Il y a quatre principes que je considère non négociables :

- Le tournage doit être guidé, pas improvisé.
- Chaque template doit raconter une histoire avec un début, un développement et une conclusion.
- Le montage doit être déterministe : le même template et les mêmes sources doivent produire un résultat reproductible.
- Le traitement vidéo doit fonctionner localement, sans nécessiter systématiquement un serveur ou une connexion Internet.

# **2. Expérience utilisateur et parcours fonctionnel**

Je propose une navigation composée de cinq sections principales.

**Short Film Maker**

HOME · DISCOVER YOUR NEXT FILM

[Planning for the future | HSBC Private Bank](https://images.openai.com/static-rsc-4/I-SznMbP0OP5okUGYutt84lX3UmLyOFsIwvjWDcrfKLMBiRhSscCI9F4g03zJbX2o-teDayZf-4xJkpgLOzd0TaaAQH17uf5JCIDW9Bhoq5lf4NtOXq8fuh9ptJEoxh8NIRMrxITNFtTzdO72TFlWwrNoF2O_D7a3zPasNmpsrc?purpose=inline)

**Create something cinematic**

Choose a story and let us guide your camera.

**Start a new film**

**Explore templates**

[The Best Photographs From 31 Countries, According to the World Photography Awards | PetaPixel](https://images.openai.com/static-rsc-4/OWvK9JIfRL1kZOrnXUZ3zBgoGoGqCbbWrMgdWCZQGwUjxRk_FKyodV_k6vW2jMd1ChrACboMzgJXkwhh7XJs2Ef6UL8deaV5_DciKWtkEee6z31MfudanAH1-ggfSFc8sxLDJXKcou1x5Od1hwjjRz9Ut_0j9Ent7Vt_Ft5fShQ?purpose=inline)

**Travel Stories**

Travel and adventure

[Analogue Adventures – Part 13: Fujifilm 200 - phillipreeve.net](https://images.openai.com/static-rsc-4/d-dxTE-IxqEZcYxnLlMpeT-c3V9HI5CL5W-DQKF24Q3MR8sNgN3BwZEFPzenZC8AnV5-bMsBMjqWjpGPYhW2wRVo35Xe9Pxm9jPZFuyqaWv4VRRwRaAY_vZcchbKfIu45aJTfzV0XWbnGTyioEhSPOjxFnR6LgWRvf58jUH9D4I?purpose=inline)

**Lifestyle**

Personal stories

[Should We Have a Wedding Videographer? Twelve Reasons You Need One — Sinclair Wedding Films](https://images.openai.com/static-rsc-4/5zFJUd1SM-ffLlTn3HAE6r8DVFl6ZrCEO1TkY2ccOnI4ECh0xemxmp3yWraV7UVneHuVzn-qkBqe5Xz9hk1BmXRMjM3otISRMIlGoSkdMHhYPRC-lhAmKt00d5kwSeRX1gSOgFwfN4N4Q_Dvom71ztGcaOqf6dN-v31SMIcIULM?purpose=inline)

**Memories**

Family and events

[MUI 無為 — Haute Japanese Cuisine](https://images.openai.com/static-rsc-4/dlfRSNP_ToBPzmYhLsgYhv-sdroyP3EuPGYZ95DVTkCHribFC-9GecWum5kSYzYuiifemimApT9M_9AtloDdElmH5uOMCdPCRtGVoNr9ZIE9V0QUzBqAON5Jtj6hvz9nufOX5cYseipklCoxVCxDCtgnGZSwP4Uw_e1yHbiUcGU?purpose=inline)

**Commercial**

Products and businesses

Home

Templates

My Films

Profile

Illustration conceptuelle de l'interface, et non maquette de l'application développée.

## **2.1. Parcours de création**

1. **Découvrir**

   L'utilisateur parcourt les catégories et découvre les films possibles.
2. **Choisir un template**

   Il visualise un aperçu du film final, sa durée, son format et les plans nécessaires.
3. **Préparer le tournage**

   L'application présente les scènes à réaliser et les conditions recommandées.
4. **Filmer**

   L'utilisateur réalise chaque plan avec l'assistance de l'application.
5. **Générer le film**

   Le moteur assemble les séquences, la musique, les transitions et les effets.
6. **Prévisualiser et exporter**

   L'utilisateur valide le résultat ou effectue quelques ajustements.

Le point important : l'utilisateur doit pouvoir interrompre le tournage, fermer l'application et reprendre son projet ultérieurement.

# **3. Le système de templates : le cœur du produit**

C'est probablement la partie la plus importante de toute l'architecture.

Je recommande de concevoir un système de templates indépendant du code de l'application.

Un template est une définition structurée d'un film, pas simplement un ensemble de filtres.

## **3.1. Classification de la bibliothèque**

Je partirais sur six grandes familles.

| Famille    | Exemples de templates                        |
| ---------- | -------------------------------------------- |
| Travel     | Travel Diary, Road Trip, City Escape, Nature |
| Lifestyle  | Daily Routine, Fashion, Coffee Moments       |
| Memories   | Wedding, Birthday, Baby Memories             |
| Commercial | Product Showcase, Restaurant Promo           |
| Sports     | Football Highlights, Gym Motivation          |
| Cinematic  | Film Noir, Vintage, Retro, Dramatic Story    |

Chaque template possède plusieurs attributs :

- Nom et catégorie.
- Vidéo de démonstration.
- Durée finale.
- Nombre de plans.
- Format vidéo.
- Niveau de difficulté.
- Conditions de tournage.
- Musique associée.
- Effets et transitions.
- Compatibilité avec les différents niveaux de qualité.

## **3.2. Un template est constitué de scènes et de plans**

Il faut distinguer trois niveaux :

**Film → Scènes → Plans**

Exemple :

## **Travel Cinematic**

30 secondes

**SCÈNE 1 — Introduction**

[TerraSatch — Field Intelligence for Backcountry and Remote Operations](https://images.openai.com/static-rsc-4/LMAEaAKC3w_a2-JdDO6HDpxNUc46D3WqkyC_Lj-gPu58r2Btd5PnLlgIKUKy3QEhONKSxwZcvZZ5TudeRobKePuiIA8Q8pYb2ygZY1WcNQqQd0G31xy3YlmCLPBQeUIiSsc7UgJbp-KucYcVAk5mMGQOSUgw8-MqNEzZCag6x0E?purpose=inline)

**Plan 01 — Establishing shot**

3 secondes · Plan large · Caméra fixe

**SCÈNE 2 — Exploration**

[The man walking against Vestrahorn Mountain at the Stokksnes](https://images.openai.com/static-rsc-4/cGkBLnK6pHT-xUYG561JPqhnVUW6Iz2rmLLgkeulPDcORjMfM4PFxemxBiNlSb2y5QoJlLfbxLU7Z2cuorlRz4uxln84vkN8Ga4yc3yLPG_FSnmSueCBUsjAi4ZQ7uYmPQg2EfgP5A5o-ZpEELEWxvsgbwIofOpkQYs83SCt3ZR38jm8viNWZH6NNXg0fKPb?purpose=inline)

**Plan 02 — Tracking shot**

4 secondes · Suivi latéral · Mouvement lent

[Back Home - Royalty Free Hip-Hop Beat  – 20DollarBeats.com](https://images.openai.com/static-rsc-4/mycj4fn3rxiXvmyvn3Tr9bSd1vgCB0LXjp17XkRW-I3xj3HWHBompJWNg1lEYDt3h5JOflJRyQ1ZUbOVlZctCUgPRSlSZO69ofPVqygljRPyn6c8hffFLQA-CxysSf1tANUcnm1UTX2_LuUJrfVNkmu3qYoI_U4LQ9pqFi0PVxw?purpose=inline)

**Plan 03 — Detail shot**

2 secondes · Gros plan · Caméra fixe

**SCÈNE 3 — Conclusion**

[Jordan Adventure Tours - A Pioneers Travel](https://images.openai.com/static-rsc-4/wQYC7AzqpPr-DR2yPr7Ix_3PjqNuNYJsIaKB8u-SZ1e1B2wv5rUIb0qe8LS0jqIedTuSgXSVZbRvU_bewRBv9f0UHBI8bK-4-lWyajVLGgrtPXf8swzn1Af5zyhL4CK5gZZDgBvvH6z7pUUCpVkwvM5bWJfBHv4bC6nzDSeAQKI?purpose=inline)

**Plan 04 — Final shot**

5 secondes · Plan large · Ralenti possible

Exemple simplifié : un template réel peut contenir davantage de plans et de scènes.

Cette hiérarchie permettra de réutiliser les mêmes plans dans différents templates.

## **3.3. Format technique des templates**

Je recommande JSON pour définir les templates.

Exemple simplifié :

```
{
  "id": "travel_cinematic_001",
  "name": "Travel Cinematic",
  "category": "travel",
  "duration": 30,
  "aspectRatio": "9:16",
  "qualityProfile": "cinematic",
  "shots": [
    {
      "id": "shot_01",
      "title": "Establishing Shot",
      "duration": 3,
      "cameraMovement": "static",
      "shotType": "wide",
      "instruction": "Film a wide landscape",
      "minSourceDuration": 5,
      "stabilization": true
    },
    {
      "id": "shot_02",
      "title": "Tracking Shot",
      "duration": 4,
      "cameraMovement": "tracking",
      "shotType": "medium",
      "instruction": "Follow the subject slowly",
      "minSourceDuration": 6,
      "stabilization": true
    }
  ],
  "music": {
    "id": "travel_ambient_01"
  },
  "transitions": {
    "default": "crossfade"
  }
}
```

En production, il faudra ajouter les plages de sélection temporelle, les contraintes caméra, les effets, les pistes audio, les variantes de ratio, les textes et les règles de remplacement.

**Décision d'architecture importante :** les templates ne doivent jamais contenir directement du code Kotlin. Le moteur interprète leur configuration.

Cela permettra d'ajouter des modèles depuis un serveur ou un catalogue téléchargeable sans publier une nouvelle version de l'application.

# **4. Le tournage guidé (Guided Camera)**

C'est la fonctionnalité qui donnera une identité particulière à Short Film Maker.

## **4.1. Écran de tournage**

L'utilisateur doit voir simultanément :

- L'image de référence du plan.
- Le retour caméra en direct.
- Une indication du mouvement à effectuer.
- La durée de tournage recommandée.
- Un guide de cadrage.
- Un bouton pour enregistrer.
- Un bouton pour recommencer.

**TRAVEL CINEMATIC**

Shot 03 / 08

[240mm Telephoto Lens for iPhone 17 Pro — True Optical Zoom & Tele Compression | ShiftCam Gear](https://images.openai.com/static-rsc-4/BPbwXt12H8tF0Uvo_KPVu6qRGFFt_igyJlYyRj84V6FFzhFIwFpMEo6J0DwQoGcfo38EEB9I4jbpSBQFNSLv87GQZTD7yHgbLGKfRSIOedfXma01NHyjBya6d1GeQW_O7DFP6CPcGGkcyMBe3ABWSyRorQe4oufOwMDFuiT2DBU?purpose=inline)

## **Tracking Shot**

Suivez lentement le sujet en maintenant une distance constante.

Durée conseillée : 6 secondesObjectif : 4 secondes utilisables

Maquette illustrative du module de tournage

## **4.2. Instructions de tournage intelligentes**

Il faut construire un petit dictionnaire de techniques cinématographiques.

| Technique      | Instruction                               |
| -------------- | ----------------------------------------- |
| Static shot    | Maintenir la caméra immobile              |
| Pan left/right | Tourner lentement horizontalement         |
| Tilt up/down   | Incliner verticalement                    |
| Tracking shot  | Suivre un sujet en mouvement              |
| Push in        | Avancer doucement vers le sujet           |
| Pull out       | Reculer doucement                         |
| Reveal shot    | Faire apparaître progressivement le sujet |
| Orbit shot     | Tourner autour du sujet                   |
| Close-up       | Filmer un détail de près                  |
| Wide shot      | Montrer l'ensemble de la scène            |

L'application ne doit pas uniquement afficher ces noms. Elle doit montrer une courte animation ou une vidéo de démonstration.

## **4.3. Assistance pendant le tournage**

Je recommande de développer progressivement trois niveaux d'assistance.

**Niveau 1 — Instructions simples**

- Afficher un exemple.
- Afficher une durée.
- Afficher le cadrage recommandé.
- Vérifier que la vidéo a été enregistrée.

**Niveau 2 — Assistance technique**

- Détection de stabilité.
- Détection de flou.
- Détection de mouvements trop rapides.
- Vérification de l'exposition.
- Alerte en cas de sous-exposition importante.

**Niveau 3 — Assistance intelligente**

- Détection du sujet principal.
- Vérification de sa position dans le cadre.
- Détection de mouvements adaptés au plan demandé.
- Proposition de recommencer si la prise est mauvaise.

Je ne chercherais pas à développer immédiatement un système de reconnaissance complexe. Une bonne expérience de tournage peut déjà être obtenue avec les niveaux 1 et 2.

## **4.4. Gestion des prises de vue**

Un plan ne doit pas obligatoirement correspondre à une seule vidéo.

L'utilisateur peut réaliser trois prises :

- Take 1 : insuffisante.
- Take 2 : acceptable.
- Take 3 : préférée.

L'application conserve les trois et permet de choisir la meilleure.

Elle doit également autoriser :

- La suppression d'un plan.
- Le remplacement d'un plan.
- La relecture immédiate.
- La mise en pause du projet.
- Le retour à un plan précédent.

C'est essentiel pour éviter de recommencer tout un tournage à cause d'une seule séquence ratée.

# **5. Le moteur de montage automatique**

C'est la partie qui déterminera véritablement la qualité du produit.

Je séparerais le moteur en quatre sous-systèmes.

## **Automatic Film Engine**

**1. Source Analyzer**

Analyse les vidéos et leurs caractéristiques

**2. Template Interpreter**

Associe les plans aux instructions du template

**3. Timeline Generator**

Construit les pistes vidéo, audio et effets

**4. Rendering Engine**

Génère le fichier vidéo final

**Final Cinematic Film**

MP4 prêt à partager

## **5.1. Analyse des séquences**

Pour chaque vidéo enregistrée, il faudra récupérer :

| Donnée      | Utilité                          |
| ----------- | -------------------------------- |
| Durée       | Vérifier la durée minimale       |
| Résolution  | Choisir le format de sortie      |
| FPS         | Adapter la lecture               |
| Orientation | Éviter les mauvaises rotations   |
| Exposition  | Détecter les images trop sombres |
| Netteté     | Détecter les plans flous         |
| Mouvement   | Identifier les plans dynamiques  |
| Sujet       | Vérifier le contenu du plan      |

Il ne faut pas nécessairement analyser chaque image. Des échantillons de quelques images par seconde peuvent suffire pour beaucoup de contrôles.

## **5.2. Sélection des meilleurs passages**

Supposons que l'utilisateur filme une séquence de 10 secondes, mais que le template n'en utilise que 3.

Le moteur doit identifier le passage le plus intéressant.

Pour une première version, on peut utiliser une fonction de scoring :

\\[ Score = w_1S + w_2M + w_3E + w_4C \\]

Où :

- \\(S\\) : netteté.
- \\(M\\) : qualité du mouvement.
- \\(E\\) : qualité de l'exposition.
- \\(C\\) : adéquation du cadrage.

Les coefficients dépendent du type de plan.

Par exemple, pour un plan fixe de paysage, on privilégiera la stabilité et la composition. Pour un plan d'action, on donnera davantage d'importance au mouvement.

Attention : ces critères ne suffisent pas à déterminer automatiquement la meilleure prise artistique. Il faudra permettre à l'utilisateur de choisir manuellement.

## **5.3. Le montage cinématographique**

Un bon film ne se limite pas à enchaîner des clips.

Il faut définir :

**Rythme**

- Plans courts pour les séquences dynamiques.
- Plans longs pour les scènes contemplatives.
- Accélération progressive.
- Alternance de plans larges et rapprochés.

**Transitions**

[Dissolve Defined in Video: Understanding this Classic Transition Technique](https://images.openai.com/static-rsc-4/7-d1y7kKhfVLmIlGtuKsZctij6ds4DDSJH3KtBsO8vookgNDmB_0VHfvunlffUIuSMzjO_yzN52yydpGerAAdSZCEx47AgKkdXN2oe0TbXR60MB2-quRf8DbIlG1RCceCHMyXX49gkNF5fNOhj-hirPP4W2z6IuixgEJydnOpds?purpose=inline)

**Cross dissolve**

Fondu entre deux scènes

[What is a Whip Pan? Definition & Examples from Film - FilmDaft](https://images.openai.com/static-rsc-4/pcVzFV8Y2RA__TGZGgkxVF3w9Y4bUAg8BEpVwFAqDGDAbiPxIxuvnQE34NyCsAvRV6-XEr4yRbc5isU0o5dfu7fyNMhbFIUSx51kXxyyixnmSrNugLmfrwS0nPR6G9PCEiHTnse7oNKVNLQjDhdGZf9p2vi7dQqv1BX5T4P6lD8?purpose=inline)

**Whip transition**

Transition dynamique

[Match Cuts & Creative Transitions with Examples - Editing Techniques](https://images.openai.com/static-rsc-4/S5PKAKB51OQ3d_XnxUGyxR9NTjr-p6TZK9ogmuiKveHVKMMSqdRiAIQsAh_Ying94ne_t3S7h5ff-t8MgA0uGnQCb8OqTjR7WSjIGvnFJHxbI6cDceWqHkQjoQYaAYOKZYeVdFgADcr6a-hZVBZjZgpwyYy8Mq6q8wQbqTkzTFE?purpose=inline)

**Match cut**

Raccord visuel

[Fade to Black in Final Cut Pro: Easy Tutorial + Best Alternative](https://images.openai.com/static-rsc-4/Imdo-uO_5RGbNxwds_f-iy7-fJHzSNQa17T37iJRwUwDFul1C3t0vJ4UC_xrLgP2SjLGE0iCW-g4fQHo4IPnxibpU69xy-R5UXWtrSC92Kld_BuoV_A4-6w2pNTv3EXojUqwU-A5cgppEVmFxOKbGcT25NIHYroC02icXI89C6M?purpose=inline)

**Fade**

Ouverture ou fermeture

**Color grading**

Je développerais des profils visuels réutilisables :

- Warm Cinema.
- Teal & Orange.
- Vintage Film.
- Natural Landscape.
- Moody Dark.
- Clean Commercial.

Il faut distinguer les LUT de l'étalonnage complet : une LUT ne corrigera pas automatiquement une mauvaise exposition ou une balance des blancs incorrecte.

## **5.4. Deux profils de rendu**

Tu souhaites les deux univers : cinéma et réseaux sociaux. Je recommande de les traiter comme des profils de rendu, indépendants du template.

| Paramètre     | Cinematic                | Social Media   |
| ------------- | ------------------------ | -------------- |
| Rythme        | Progressif et travaillé  | Rapide         |
| Transitions   | Discrètes et artistiques | Dynamiques     |
| Color grading | Plus élaboré             | Plus contrasté |
| Titres        | Typographie cinéma       | Titres animés  |
| Musique       | Ambiante ou orchestrale  | Rythmée        |
| Durée         | 20–90 secondes           | 10–45 secondes |
| Formats       | 16:9 et 9:16             | 9:16 et 1:1    |

Un même tournage pourrait ainsi générer deux versions différentes sans devoir filmer à nouveau.

# **6. Architecture technique Android**

Je recommande une architecture native Kotlin, avec Jetpack Compose et une architecture modulaire.

## **6.1. Stack technologique**

| Domaine          | Technologie                             | Responsabilité        |
| ---------------- | --------------------------------------- | --------------------- |
| Langage          | Kotlin                                  | Logique applicative   |
| Interface        | Jetpack Compose                         | UI                    |
| Architecture     | MVVM + Clean Architecture pragmatique   | Organisation          |
| Navigation       | Navigation Compose                      | Navigation            |
| Caméra           | CameraX                                 | Capture               |
| Analyse vidéo    | MediaExtractor + MediaMetadataRetriever | Métadonnées et images |
| Lecture          | Media3 ExoPlayer                        | Preview               |
| Montage          | Media3 Transformer                      | Encodage et effets    |
| Base locale      | Room                                    | Projets et prises     |
| Préférences      | DataStore                               | Paramètres            |
| Tâches différées | WorkManager                             | Opérations adaptées   |
| IA embarquée     | ML Kit / TensorFlow Lite                | Analyse intelligente  |

CameraX est le point de départ recommandé par Android pour les nouvelles applications caméra. Il permet notamment de gérer la capture vidéo, la résolution et les capacités matérielles disponibles.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+1



Media3 Transformer est une base intéressante pour le montage : découpage, mise à l'échelle, filtres, superpositions, gestion de certains contenus HDR et export.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+1



## **6.2. Organisation des modules**

Je déconseille de mettre toute la logique dans un seul module Android.

Voici une organisation pragmatique :

```
app/
│
├── core/
│   ├── common/
│   ├── database/
│   ├── media/
│   ├── camera/
│   └── design/
│
├── feature/
│   ├── home/
│   ├── templates/
│   ├── guided_camera/
│   ├── project/
│   ├── editor/
│   ├── export/
│   └── settings/
│
├── domain/
│   ├── model/
│   ├── repository/
│   └── usecase/
│
├── data/
│   ├── repository/
│   ├── local/
│   └── remote/
│
└── engine/
    ├── template/
    ├── analyzer/
    ├── timeline/
    ├── effects/
    └── renderer/
```

Le moteur de montage doit être indépendant des écrans Compose. Cela facilitera les tests et les évolutions.

## **6.3. Base de données locale**

Je recommande les entités suivantes :

| Table        | Rôle                      |
| ------------ | ------------------------- |
| Template     | Informations du modèle    |
| TemplateShot | Définition de chaque plan |
| Project      | Projet de film            |
| ProjectShot  | Plans d'un projet         |
| VideoTake    | Prises de vue             |
| MusicTrack   | Pistes musicales          |
| RenderJob    | Historique des exports    |

Relations principales :

```
Template
   |
   └── TemplateShot

Project
   |
   ├── ProjectShot
   |      |
   |      └── VideoTake
   |
   └── RenderJob
```

Les chemins des fichiers doivent être stockés sous forme d'URI ou de références locales gérées par l'application. Il ne faut pas dépendre de chemins absolus fragiles.

## **6.4. Moteur de rendu : une décision technique importante**

Je ne baserais pas toute la solution sur Media3 Transformer sans vérifier ses limites.

En particulier, la documentation actuelle de Media3 indique que les compositions ne prennent pas encore en charge les fondus enchaînés entre pistes vidéo ou audio.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+1



Or, les transitions cinématographiques sont importantes pour ton produit.

Je recommande donc une architecture hybride :

**Rendering abstraction layer**

**Media3 Transformer**

Découpage, crop, rotation, effets simples, overlays et encodage.

**Custom GPU Renderer (OpenGL ES)**

Transitions avancées, effets temporels et composition de plusieurs couches.

**Audio Engine**

Mixage, synchronisation, fondus et gestion du volume.

Les trois composants sont pilotés par une même timeline. Le renduur choisi dépend des capacités de chaque opération.

Je ne développerais pas immédiatement un moteur GPU complet. Je commencerais avec Media3 et des coupes franches, fondus simples lorsqu'ils sont réalisables, titres et filtres. Le moteur GPU deviendrait une évolution ciblée pour les transitions avancées.

Il faut également prévoir des tests sur différents appareils : les capacités d'encodage, les profils HDR, les résolutions et les fréquences d'images ne sont pas identiques partout. CameraX permet notamment de vérifier les capacités réelles de chaque appareil.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+1



# **7. Gestion des performances et qualité**

Un point souvent sous-estimé dans les applications de montage vidéo est la consommation des ressources.

Short Film Maker doit fonctionner sur des appareils de gammes différentes.

## **7.1. Profils de compatibilité**

Je recommande trois profils automatiques.

| Profil   | Capture                           | Export         |
| -------- | --------------------------------- | -------------- |
| Standard | 1080p / 30 FPS                    | 1080p          |
| Advanced | 1080p / 60 FPS ou 4K / 30 FPS     | 1080p ou 4K    |
| Premium  | Selon capacités caméra, HDR et 4K | 4K si supporté |

Il ne faut jamais proposer un paramètre que le téléphone ne peut pas gérer correctement.

Le Xiaomi 13 Ultra peut servir de premier appareil de référence pour les tests, mais il faudra tester aussi des smartphones Android plus modestes.

Je recommande de créer une classe `DeviceCapabilityManager` qui interroge :

- Résolutions vidéo supportées.
- Fréquences d'images.
- Capacités HDR.
- Encodeurs disponibles.
- Capacités de stabilisation.
- Mémoire et espace disponible.

CameraX propose des mécanismes de sélection de qualité et des API pour certaines capacités avancées, notamment la capture haute fréquence et le HDR.&#x20;

[image](https://www.google.com/s2/favicons?domain=https://developer.android.com\&sz=32)

Android Developers+2



**Attention au Xiaomi 13 Ultra :** utiliser CameraX ne signifie pas reproduire intégralement le traitement propriétaire de l'application caméra Xiaomi. Certains traitements, optimisations d'objectifs et fonctionnalités photographiques peuvent ne pas être exposés aux applications tierces. Il faudra tester la caméra principale, les différents objectifs et les capacités vidéo réelles sur cet appareil.

## **7.2. Optimisation du stockage**

Les fichiers vidéo peuvent rapidement occuper plusieurs gigaoctets.

Je recommande :

- Stocker les prises originales.
- Créer des miniatures légères.
- Utiliser des proxies basse résolution pour la prévisualisation.
- Ne générer le rendu final qu'au moment voulu.
- Permettre la suppression des prises inutilisées.
- Proposer le nettoyage des fichiers temporaires après export.

Le rendu final doit être réalisé dans un service adapté aux opérations longues, avec notification et possibilité d'annulation. WorkManager sera plutôt destiné aux tâches différées telles que le téléchargement de templates ou le nettoyage.

## **7.3. Gestion de la batterie et de la température**

Il faudra aussi :

- Surveiller la température pendant les exports.
- Adapter la résolution si le téléphone surchauffe.
- Éviter d'analyser inutilement chaque image.
- Libérer les ressources caméra lorsqu'elles ne sont plus nécessaires.
- Préserver le projet en cas d'arrêt de l'application.

# **8. Fonctionnalités complémentaires à forte valeur ajoutée**

Voici les fonctionnalités que je développerais après la première version.

## **8.1. Smart Shot Assistant**

[Fotograferen met een smartphone](https://images.openai.com/static-rsc-4/yMgqzTe7CnGP4hV6aqQddAMo94wPC8i2PqWfP-p8Br3c0vSDJ_RwxaQAK49Zig0tFqEMIc3qr0HOc3eOg1_HX4sbSJypRlygCp6vzdEN0k-2zNudOTQGvHBOv_vLBopwJvVCNzAEAtpLB6mcoYZ1ycDH1sH4LuEs25-6wBItZNo?purpose=inline)

[苹果、华为、OPPO新春短片来袭，移动影像工业化大战一触即发 - 雷科技](https://images.openai.com/static-rsc-4/KAnax7HkzUClTIAdett-kBrKPYscU-hUZDGLPI0Zbi-LWmkgnDEkCki5PpeTHBfdXowxwwKBL2lNC5JO_0MuDPm0XowtrVBmI9PPHktfWORJUjwCBnIV0wv1fmzS_l1yNjp7DW_-PNWfTBTuii1P-q7hOoBUbvJC9e-zmxeW_bU?purpose=inline)

[Tuto complet Blackmagic Camera : filmer comme un pro avec son smartphone (2026) — Ecole des vidéastes](https://images.openai.com/static-rsc-4/VLIEr5tt8O8UmqgwJMyHU3eOBfhYoC6D-A1E0dgmhhBwfMtDjsgMJTdWZkXRkhlNdKrg2Q-R_scC9luUUN8eV70Yo3ZcmFwCaKn_gEGkdoGv-CE-_LpV_UoZGgdp30Bhx6fZf0RRVq8OHJOSFQwwf6oFoVLpNXMM99jGjDjmU_U?purpose=inline)

10

Un assistant capable de conseiller l'utilisateur sur :

- La composition du cadre.
- La stabilité de la caméra.
- La mise au point.
- L'exposition.
- Le mouvement attendu.

## **8.2. Multi-version Film**

Une fonctionnalité particulièrement intéressante :

L'utilisateur réalise un seul tournage et génère plusieurs versions.

[Forrest Gump Stops Running | Forrest Gump](https://images.openai.com/static-rsc-4/YRsYfmBgU0MeI1j_gqLhHukO6z2yTQY0ZtMPhb6cEMDIEsJnHH-VsT2ZyLxsHsfBU4eWhbHqLLsI6orjbDiuVWlcw8ErtpF5TGaqXNxxmlND7-XoymMRbjAnLaJ4CMkbesf7PqTyOXzaxB0jx4cCcwOb0MnXFn8MFRjw1G_Mwdw?purpose=inline)

**Cinema Edition**

16:9 · 30 secondes

[Filmmaker Travel Reel Song - Pippit](https://images.openai.com/static-rsc-4/8m56LVK8-MbGlumwPdW2XA6SpyG06ysDjR2uJvRR_Viw2uqobJQ63LzPmemfmknokL4HTo82XMvDpTpns578D4zD_VYocqaTr0EJ08TaErQiWmwUMGKqR-fdif4w1fhD49CLPFZsQXkIWwf8hIe-_QNyiLfMOtlBvo6Xykh_JXs?purpose=inline)

**Social Edition**

9:16 · 20 secondes

## **8.3. Template Variations**

Un même template pourrait proposer plusieurs identités visuelles :

- Cinematic Warm.
- Cinematic Cool.
- Vintage.
- Dynamic Social.
- Minimalist.

Le tournage reste identique ; seule la recette de montage change.

## **8.4. Template Marketplace**

À terme, les créateurs pourront concevoir et publier leurs propres templates.

C'est une possibilité intéressante pour faire évoluer la bibliothèque sans devoir tout développer en interne.

Il faudra toutefois prévoir un système de validation des templates, des ressources musicales et des droits d'utilisation.

# **9. Plan de développement réaliste**

Je ne recommande pas de développer immédiatement toutes les fonctionnalités décrites. Il faut construire un premier produit techniquement solide.

## **Roadmap proposée**

1. **Étape 1 — Fondations**

   Priorité maximale
   - Structure Android.
   - Navigation et interface.
   - Catalogue de templates.
   - Modèle JSON.
   - Base Room.
   - Gestion des projets.
2. **Étape 2 — Guided Camera**
   - CameraX.
   - Affichage des instructions.
   - Capture des plans.
   - Gestion des prises multiples.
   - Sauvegarde et reprise.
3. **Étape 3 — Automatic Film Engine**
   - Lecture des vidéos.
   - Sélection temporelle.
   - Timeline automatique.
   - Musique et titres.
   - Transitions de base.
   - Export 1080p.
4. **Étape 4 — Qualité cinématographique**
   - Color grading.
   - Ralentis.
   - Speed ramping.
   - Transitions avancées.
   - Profils de rendu.
   - Export 4K compatible.
5. **Étape 5 — Intelligence**
   - Détection des sujets.
   - Analyse des mouvements.
   - Évaluation des prises.
   - Sélection automatique.

## **9.1. Les 10 templates initiaux**

Je choisirais les dix modèles suivants pour couvrir différents scénarios :

| Template           | Durée cible | Plans |
| ------------------ | ----------- | ----- |
| Travel Cinematic   | 30 s        | 8     |
| Weekend Escape     | 20 s        | 6     |
| City Discovery     | 30 s        | 8     |
| A Day in My Life   | 30 s        | 9     |
| Coffee Moments     | 15 s        | 5     |
| Birthday Memories  | 30 s        | 8     |
| Baby Memories      | 30 s        | 8     |
| Product Showcase   | 20 s        | 6     |
| Food Commercial    | 20 s        | 7     |
| Cinematic Portrait | 15 s        | 5     |

Ces modèles devront être accompagnés de véritables vidéos de démonstration et de consignes de tournage testées.

## **9.2. Critères de validation du MVP**

Je considérerais le MVP comme réussi si :

- Un utilisateur débutant peut réaliser un film sans aide extérieure.
- Un projet peut être interrompu et repris.
- Chaque plan peut être remplacé individuellement.
- Le moteur produit un film complet sans intervention manuelle.
- L'export fonctionne sur plusieurs catégories de téléphones.
- La synchronisation musicale ne dérive pas.
- Le rendu respecte les dimensions et la fréquence d'images demandées.
- Aucun projet n'est perdu lors d'un échec d'export.

# **10. Modèle économique**

Je privilégierais un modèle Freemium.

| Version gratuite                    | Version Premium             |
| ----------------------------------- | --------------------------- |
| 5 à 10 templates                    | Bibliothèque complète       |
| Export 1080p                        | Export 4K compatible        |
| Effets de base                      | Effets avancés              |
| Musiques gratuites sélectionnées    | Catalogue musical étendu    |
| Quelques profils colorimétriques    | Tous les profils            |
| Nombre limité de projets simultanés | Gestion étendue des projets |

Un achat ponctuel de packs de templates pourrait également compléter l'abonnement.

Il faudra éviter de rendre le fonctionnement de base dépendant du cloud : le tournage, le montage et l'export doivent rester locaux.

# **11. Les décisions techniques que je recommande de figer**

Voici les choix que je retiendrais comme base de développement.

**Architecture initiale**

Recommandée

| Élément        | Décision                 |
| -------------- | ------------------------ |
| Plateforme     | Android natif            |
| Langage        | Kotlin                   |
| UI             | Jetpack Compose          |
| Architecture   | MVVM + Clean pragmatique |
| Caméra         | CameraX                  |
| Montage        | Media3 Transformer       |
| Effets avancés | Moteur GPU évolutif      |
| Base locale    | Room                     |
| Templates      | JSON                     |
| IA             | Locale et progressive    |
| Backend        | Non obligatoire au MVP   |
| Fonctionnement | Local-first              |

**Philosophie technique**

Construire un moteur de templates et de montage réutilisable plutôt que développer dix applications de montage différentes.

# **12. Ce que je propose comme prochaine étape**

Avant de commencer le développement, je pense qu'il faut produire un document de conception plus opérationnel : le **Product Requirements Document (PRD)**, accompagné d'une spécification technique.

Je procéderais dans cet ordre :

1. **Conception UI/UX** : toutes les interfaces, du choix du template à l'export.
2. **Spécification du moteur de templates** : format JSON définitif et règles d'interprétation.
3. **Spécification du Guided Camera** : fonctionnement détaillé de chaque étape du tournage.
4. **Spécification du moteur de montage** : timeline, transitions, effets et synchronisation musicale.
5. **Architecture du projet Android** : modules, classes, interfaces et modèles de données.
6. **Backlog de développement** : tâches techniques indépendantes, tests et critères d'acceptation.

Quelques documentations de référence à conserver :

- [CameraX – Documentation officielle](https://developer.android.com/media/camera/camerax?authuser=90\&utm_source=chatgpt.com).
- [Media3 Transformer – Guide de montage](https://developer.android.com/media/implement/editing-app?utm_source=chatgpt.com).
- [Media3 Composition – Gestion des compositions vidéo](https://developer.android.com/media/media3/transformer/composition?utm_source=chatgpt.com).
- [CameraX – Notes de versions](https://developer.android.com/jetpack/androidx/releases/camera?utm_source=chatgpt.com).

**Mon conseil :** commençons par concevoir précisément le moteur de templates et le Guided Camera avant de développer les autres modules. Ce sont les deux éléments qui différencieront réellement ton application de CapCut, InShot et des éditeurs vidéo classiques.

L'objectif est de disposer d'une architecture suffisamment solide pour passer de 10 à 100, puis 500 templates, sans devoir reconstruire le moteur à chaque évolution.