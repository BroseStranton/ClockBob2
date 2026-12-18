# CLAUDE.md : ClockBob

Widget Android d'écran d'accueil affichant l'heure et la date, avec fontes importables, gras / semi-gras et fond semi-transparent réglable.

## Consignes de travail

- Répondre en français. Commentaires et textes de l'interface en français.
- Lire uniquement les fichiers utiles à la demande (voir la carte ci-dessous).
- Faire des modifications ciblées, sans réécrire ni reformater le reste.
- Java seul, **aucune dépendance externe**, pas d'AndroidX (`android.useAndroidX=false`).
- Si la structure ou un comportement décrit ici change, mettre ce fichier à jour.

## Build

- APK debug compilé par GitHub Actions à chaque push (`.github/workflows/build.yml`), artefact `clockbob-apk`.
- Commande : `gradle assembleDebug` (Java 17, Gradle 8.13, pas de wrapper dans le dépôt).
- `minSdk 26`, `targetSdk 29`, `compileSdk 33`. Version dans `app/build.gradle` (`versionCode` au format AAAAMMJJ).
- Aucun test automatisé.
- Package : `com.example.horlogewidget`.

## Carte des fichiers

Code, dans `app/src/main/java/com/example/horlogewidget/` :

| Fichier | Rôle |
|---|---|
| `ClockWidgetProvider.java` | Rendu du widget en bitmap, alarme à la minute, événements système, clic |
| `FontStore.java` | Import, validation, stockage et suppression des fontes ; clés et accès aux préférences |
| `SettingsActivity.java` | Écran principal des réglages (icône de l'application) |
| `DeleteFontActivity.java` | Liste et suppression des fontes |

Ressources, dans `app/src/main/res/` :

- `layout/activity_settings.xml` : écran des réglages
- `layout/activity_delete_font.xml`, `layout/item_font_row.xml` : écran de suppression
- `layout/widget_clock.xml` : widget (`img_bg` pour le fond, `img_clock` pour le texte)
- `xml/clock_widget_info.xml` : taille et redimensionnement du widget
- `values/strings.xml`, `values/colors.xml`, `values-night/colors.xml`
- `drawable/` : fonds des boutons, champs, listes et widget

## Points à connaître

**Rendu**
- Heure et date sont dessinées dans **une seule bitmap**, car `RemoteViews` ne permet pas d'appliquer un `Typeface` à un `TextClock`.
- Heure sur 5/7 de la hauteur, date sur 2/7. Taille calculée sur le chiffre le plus large, pour qu'elle ne varie pas d'une minute à l'autre.
- Bitmap suréchantillonnée (x1,5) et plafonnée à environ 700 Ko (limite IPC d'environ 1 Mo). Ne pas retirer ce plafond.
- Jours et mois sont des tableaux en dur (`JOURS`, `MOIS`). L'heure suit le réglage 12 h / 24 h du téléphone.

**Rafraîchissement**
- Une alarme par minute, reprogrammée dans `onReceive` **avant** le dessin, pour que la chaîne ne casse jamais.
- `onUpdate` est volontairement vide (évite un double dessin).
- Pas d'alarme s'il n'y a aucun widget posé.

**Réglages et fontes**
- Préférences `clockbob_prefs`. Une fonte valant `""` désigne la fonte système.
- Gras et semi-gras s'excluent.
- Gras : police système → `DEFAULT_BOLD` ; fonte importée variable (axe `wght`) → `'wght' 700` ; fonte importée à style unique → **gras artificiel forcé** (`setFakeBoldText`, graisse `WEIGHT_BOLD_FAKE`). L'axe est détecté par `FontStore.hasWeightAxis` (lecture de la table `fvar`), car `Paint.setFontVariationSettings` renvoie `true` même sur une fonte statique. Semi-gras : police système → `sans-serif-medium` ; fonte variable → `'wght' 600` ; fonte à style unique → **semi-gras artificiel** (`WEIGHT_SEMI_FAKE`, contour `FILL_AND_STROKE` d'épaisseur taille/48, réglé dans `drawFit`).
- Fontes copiées dans `getFilesDir()/fonts` : `.ttf`, `.otf`, `.ttc`, 30 Mo maximum, doublons détectés par SHA-256.
- Après un changement de réglage ou de fonte, appeler `ClockWidgetProvider.pushAll(context)`.

## Ajouter un réglage : liste de contrôle

1. Clé (et valeur par défaut) dans `FontStore`.
2. Contrôle dans `activity_settings.xml`, texte dans `strings.xml`.
3. Dans `SettingsActivity` : chargement (`onCreate`), `applySettings`, `resetSettings`.
4. Lecture dans `ClockWidgetProvider.pushAll`.
5. S'il change l'image dessinée, l'**ajouter à la clé du cache** dans `render`, sinon l'ancienne bitmap est réutilisée.
