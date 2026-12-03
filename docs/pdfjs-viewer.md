---
date: 2026-12-03
tags: [paperwork, maintenance, pdfjs]
---

# Viewer PDF vendoré

La prévisualisation PDF (`web/inbox/preview.html`) affiche le document dans un
`<iframe>` chargeant le vrai viewer complet de pdf.js (pagination, zoom, impression,
téléchargement), sous `src/main/resources/static/pdfjs-viewer/`.

## Pourquoi un vendoring

Le webjar `org.webjars.npm:pdfjs-dist` (`gradle/libs.versions.toml`, clé
`pdfjs-dist`) ne contient que l'API bas niveau de pdf.js (`build/pdf.mjs`,
`pdf.worker.mjs`, `cmaps/`, `standard_fonts/`, `wasm/`, `iccs/`) : Mozilla ne publie
le viewer complet (`viewer.html`, barre d'outils) que sous forme d'archive séparée
sur GitHub (`pdfjs-<version>-dist.zip`), pas via npm. D'où le vendoring manuel de la
seule coquille applicative (`web/viewer.html`, `viewer.mjs`, `viewer.css`, `images/`,
un `locale/` réduit à fr/nl/en-US) — le reste (cmaps, fontes, wasm, le worker) reste
servi par le webjar existant à `/webjars/pdfjs-dist/...`, pour ne pas committer
~20 Mo en double.

Le surlignage serveur (type/tag/date, analyse §6.2) continue de fonctionner : les
`<template id="highlights-page-N">` générés par Thymeleaf restent dans la page
parente, et `preview.html` clone le bon template dans chaque page via
`iframe.contentWindow.PDFViewerApplication.eventBus.on('pagerendered', ...)` — même
origine, pas de `postMessage` nécessaire.

## Ce qui a été modifié dans l'archive officielle

En partant de `pdfjs-<version>-dist.zip` (dossier `web/`), deux fichiers sont patchés
avant d'être copiés :

- **`viewer.mjs`** : dans la table `defaultOptions`, les valeurs par défaut
  `cMapUrl`, `standardFontDataUrl`, `wasmUrl`, `iccUrl`, `workerSrc`, `rendererSrc`,
  `sandboxBundleSrc` (toutes en `../build/...` ou `../web/...` par défaut) sont
  remplacées par des chemins absolus `/webjars/pdfjs-dist/...` (ex.
  `/webjars/pdfjs-dist/cmaps/`, `/webjars/pdfjs-dist/build/pdf.worker.mjs`).
- **`viewer.html`** : le `<script src="../build/pdf.mjs">` devient
  `<script src="/webjars/pdfjs-dist/build/pdf.mjs">`, et une ligne
  `<link rel="stylesheet" href="/css/application.css">` est ajoutée dans le
  `<head>` (pour que les classes `.highlight*`/`.candidate-badge*` s'appliquent
  aussi dans le document de l'iframe, qui a son propre `viewer.css`).
- **`locale/`** : seuls les dossiers `en-US/`, `fr/`, `nl/` sont gardés (et
  `locale.json` filtré aux mêmes trois clés), pas les ~110 autres langues.

## Mettre à jour la version

Quand `gradle/libs.versions.toml` (clé `pdfjs-dist`) change de version :

1. Télécharger `https://github.com/mozilla/pdf.js/releases/download/v<version>/pdfjs-<version>-dist.zip`
   et l'extraire.
2. Dans le `web/` extrait, appliquer les deux patches ci-dessus (`viewer.mjs`,
   `viewer.html`) — chercher `../build/` et `../web/` dans `viewer.mjs` pour
   retrouver les sept valeurs à remplacer, et le `<script src="../build/pdf.mjs">`
   dans `viewer.html`.
3. Copier `viewer.html`, `viewer.mjs` (+`.map` si souhaité), `viewer.css`, `images/`
   et les trois dossiers de `locale/` (+`locale.json` filtré) vers
   `src/main/resources/static/pdfjs-viewer/`, en écrasant l'existant.
4. Copier aussi le nouveau `LICENSE` de l'archive (Apache 2.0, peut changer d'année).
5. Vérifier qu'aucun chemin `../build/` ou `../web/` ne subsiste :
   `grep -n '\.\./build/\|\.\./web/' src/main/resources/static/pdfjs-viewer/viewer.mjs src/main/resources/static/pdfjs-viewer/viewer.html`
   (doit ne rien renvoyer).
6. Relancer l'app et ouvrir la prévisualisation d'un PDF : barre d'outils visible,
   surlignage présent et correctement positionné, clic sur une date surlignée
   sélectionne la date, impression/téléchargement fonctionnels.

Les deux versions (webjar et coquille vendorée) ne sont pas synchronisées
automatiquement — rien ne les lie au moment de la compilation. Une version vendorée
en retard sur le webjar continuera probablement de fonctionner (l'API change peu
d'une version à l'autre), mais il vaut mieux les garder alignées.
