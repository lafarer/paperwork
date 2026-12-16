---
date: 2026-11-30
tags: [paperwork, architecture]
---

# Architecture de Paperwork

Ce document décrit la structure du code et les décisions techniques. Le besoin et les règles métier sont dans `docs/analyse-fonctionnelle.md`, auquel il renvoie par numéro de section (§).

## 1. Contexte technique

- Application web **mono-utilisateur**, **une seule instance**, sur une machine locale ou dans un conteneur Docker sur le NAS.
- **Aucune base de données** : définitions en YAML, analyses et statistiques en fichiers JSON.
- **Deux dépendances externes lourdes** : l'extraction de texte des PDF (PDFBox, dans le processus) et l'OCR (Tesseract, en processus externe).
- **Stack** : Java 25, Spring Boot 4, Thymeleaf, Shadleaf, htmx 4. Pages rendues côté serveur, sans application JavaScript monopage.

## 2. Style d'architecture

**Un cœur métier pur, des ports seulement pour les vraies dépendances externes, et des packages organisés par fonctionnalité.**

- **Le cœur (`core`)** contient toute la logique de classement : normalisation, slugification, dates, définitions, détection, calcul du nom et du chemin. C'est du Java simple, sans Spring, sans entrées-sorties, sans horloge système (la date du jour est passée en paramètre). Il est entièrement testable par des tests unitaires rapides.
- **Des ports** (interfaces) seulement là où le cœur ou les cas d'usage dépendent de l'extérieur : extraction du texte, stockage des définitions, stockage des analyses, stockage des statistiques, fichiers de l'inbox et de l'archive. Chacun a une implémentation réelle et une implémentation en mémoire pour les tests.
- **Une coquille Spring mince** : configuration, scan de l'inbox, worker d'extraction, contrôleurs web.

**Ce qu'on ne fait pas :** une classe par cas d'usage, des objets de transfert et des conversions à chaque frontière, des modules Gradle séparés. Si une couche n'apporte rien, on ne la crée pas.

## 3. Structure des packages

```
paperwork/
├── core/                       pur, sans Spring
│   ├── document/                format de fichier (DocumentFormat), partagé par inbox/extraction/storage/web
│   ├── text/                   normalisation, correspondance texte normalisé ↔ original
│   ├── naming/                 slugification, modèles de nom et de chemin, suffixe _2
│   ├── dates/                  reconnaissance des dates, libellés, présélection
│   ├── definitions/            Type, Category, Tag, Règle, expression « contient », Definitions (instantané)
│   └── detection/              Detector : texte + définitions + choix → Proposition
├── inbox/                      scan, fichiers ignorés, stabilité, liste des documents
├── extraction/                 port TextExtractor, adaptateurs PDFBox et Tesseract, file d'extraction
├── storage/                    adaptateurs YAML (définitions), JSON (analyses, usage.json)
├── archiving/                  validation unitaire et groupée, statistiques, nettoyage
├── config/                     paramètres techniques (PaperworkProperties)
└── web/                        contrôleurs, vues Thymeleaf, fragments htmx
```

**Règles de dépendance :**
- `core` ne dépend d'aucun autre package, ni de Spring.
- `web` dépend des autres packages, aucun ne dépend de `web`.
- Les adaptateurs (`storage`, `extraction`, fichiers dans `inbox` et `archiving`) implémentent des ports définis dans le package qui les utilise.

Ces règles sont vérifiées par un test (Spring Modulith ou ArchUnit).

## 4. Le cœur métier

### 4.1 Modèle

| Élément | Rôle | Référence |
|---|---|---|
| `Type`, `Category`, `Tag`, `Rule` | définitions, objets immuables (`record`) | §3.1 à §3.4 |
| `ContainsExpression` | « l'un de » des listes « tous » | §3.5 |
| `Definitions` | instantané immuable de toutes les définitions, avec un numéro de version | §3 |
| `ExtractedText` | texte original, mots et positions par page, texte normalisé et correspondance | §5.2 |
| `UserChoices` | choix faits dans la review (type, tags, date, règle, valeurs saisies) | §5.4 |
| `Proposition` | résultat de la détection : candidats, sélections, valeurs manquantes, nom, chemin, explications | §5.3 |

### 4.2 Détection

```
Detector.detect(ExtractedText, Definitions, UserChoices, LocalDate aujourdhui) → Proposition
```

Fonction pure, déterministe. Étapes (§5.3) : type, tags, dates, règles, nom et chemin. Les choix de l'utilisateur priment à chaque étape. Chaque correspondance porte son **explication** (quel mot-clé, quelle valeur de recherche, quelle condition) et ses **positions** dans le texte original, pour le surlignage (§6.2).

### 4.3 Normalisation et surlignage

La normalisation (§3.6) produit le texte normalisé **et une table de correspondance** vers les positions du texte original. Une correspondance trouvée dans le texte normalisé est ramenée aux mots d'origine, puis à leurs rectangles sur la page.

### 4.4 Nommage

`naming` calcule le nom et le chemin à partir des modèles et des valeurs (§4). Il ne connaît pas le disque : la recherche d'un suffixe libre (`_2`, `_3`) reçoit en paramètre une fonction « ce nom existe-t-il ? ».

## 5. Ports et adaptateurs

| Port | Rôle | Adaptateur réel | Adaptateur de test |
|---|---|---|---|
| `TextExtractor` | fichier → `ExtractedText` | PDFBox (couche texte) puis Tesseract (OCR) | textes fixes |
| `DefinitionsStore` | lire et écrire les définitions | YAML dans `PAPERWORK_DATA/definitions/` | mémoire |
| `AnalysisStore` | extraction et choix par document | JSON dans `PAPERWORK_DATA/analyses/` | mémoire |
| `UsageStore` | statistiques d'utilisation | `PAPERWORK_DATA/usage.json` | mémoire |
| `InboxFiles` | lister, lire, supprimer dans l'inbox | système de fichiers | dossier temporaire |
| `ArchiveFiles` | tester l'existence, écrire dans l'archive | système de fichiers | dossier temporaire |

## 6. Flux principaux

### 6.1 Scan de l'inbox

- Un **scan périodique** parcourt l'inbox récursivement, toutes les `PAPERWORK_INBOX_SCAN_DELAY` secondes. On n'utilise pas `WatchService`, dont les notifications ne sont pas fiables sur un volume monté depuis un partage NAS (SMB, NFS).
- Les chemins correspondant à `PAPERWORK_INBOX_IGNORE` sont écartés.
- Un fichier est pris en compte quand sa taille et sa date de modification n'ont pas changé depuis `PAPERWORK_INBOX_STABLE_DELAY` secondes.
- Un fichier stable reçoit son **empreinte SHA-256**, qui identifie le document. Si aucune analyse n'existe pour cette empreinte, il est mis dans la file d'extraction.
- Les analyses dont l'empreinte ne correspond plus à aucun fichier de l'inbox (fichier supprimé ou remplacé en dehors de l'application) sont supprimées.
- Deux fichiers au contenu identique partagent la même empreinte : ils sont signalés comme doublons dans l'inbox.

### 6.2 Extraction

- Une **file bornée**, traitée par `PAPERWORK_OCR_WORKERS` workers (threads virtuels).
- **PDF** : PDFBox extrait le texte et la position des mots. Une page sans texte exploitable, **ou dont le texte est jugé illisible** (`GarbledTextDetector`, D10 - couche OCR historique de mauvaise qualité), est rendue en image (300 dpi) et passée à Tesseract.
- **JPEG, PNG** : directement Tesseract.
- **Tesseract** est lancé en **processus externe** :
  `tesseract <image> stdout -l fra+nld+eng tsv`
  La sortie TSV donne les mots, leur position et leur confiance. Le processus a un délai maximal (`PAPERWORK_OCR_TIMEOUT`). S'il est dépassé, le processus est tué et le document passe en erreur, avec un bouton « ré-analyser ».
- Les positions sont stockées **normalisées entre 0 et 1** par rapport à la page, pour être indépendantes de la résolution d'affichage.
- Le résultat est écrit atomiquement dans `analyses/<sha256>.json`.

### 6.3 Détection et affichage

- Les définitions sont gardées en mémoire comme un **instantané immuable**, remplacé d'un bloc après chaque modification (par l'interface ou par un fichier modifié à la main).
- La détection est recalculée à la demande. Elle peut être mise en cache par document, avec pour clé (empreinte, version des définitions, version des choix).
- La prévisualisation affiche la page (pdf.js pour les PDF, `<img>` pour les images) et superpose les rectangles de surlignage calculés par le serveur.
- L'avancement de l'extraction est rafraîchi par htmx (interrogation périodique d'un fragment).

### 6.4 Validation

Pour un document, puis pour chaque document d'une validation groupée :
1. Recalcul de la proposition avec les choix enregistrés. Elle doit être complète.
2. Sous un **verrou d'archivage** (une seule validation à la fois) : recherche d'un nom libre (`_2`, `_3`), création des dossiers.
3. **Déplacement** : `Files.move` atomique si l'inbox et l'archive sont sur le même système de fichiers. Sinon, copie, vérification de la taille et de l'empreinte, puis suppression de l'original.
4. Mise à jour de `usage.json`, suppression de l'analyse, suppression du sous-dossier de l'inbox s'il est vide.

Si une étape échoue, l'original reste dans l'inbox. Une copie partielle dans l'archive est supprimée.

### 6.5 Modification des définitions

- Toute écriture passe par `DefinitionsStore` : validation, copie `.bak`, écriture dans un fichier temporaire, renommage atomique, puis remplacement de l'instantané en mémoire.
- Les écritures sont sérialisées (une à la fois).
- Un scan périodique des fichiers de définitions détecte les modifications faites à la main. Un fichier invalide est signalé dans l'interface, et l'instantané précédent reste en service.

## 7. Configuration

Paramètres techniques regroupés dans `PaperworkProperties` (`@ConfigurationProperties`), modifiables par variable d'environnement.

| Paramètre | Défaut |
|---|---|
| `PAPERWORK_INBOX` | `~/paperwork/inbox` |
| `PAPERWORK_ARCHIVE` | `~/paperwork/archive` |
| `PAPERWORK_DATA` | `~/.paperwork` |
| `PAPERWORK_INBOX_IGNORE` | `.*, ._*, @eaDir, #recycle, Thumbs.db, desktop.ini` |
| `PAPERWORK_INBOX_SCAN_DELAY` | 5 s |
| `PAPERWORK_INBOX_STABLE_DELAY` | 5 s |
| `PAPERWORK_FALLBACK_PATH` | `divers/a-classer` (sous-dossier de l'archive) |
| `PAPERWORK_OCR_WORKERS` | 2 |
| `PAPERWORK_OCR_TIMEOUT` | 120 s |
| `PAPERWORK_TESSERACT_COMMAND` | `tesseract` |
| `PAPERWORK_TESSERACT_LANGUAGES` | `fra+nld+eng` |
| `PAPERWORK_TESSERACT_CHECK_DELAY` | 5 min |
| `SERVER_ADDRESS` | `127.0.0.1` |

Au démarrage, l'application vérifie que les dossiers existent (ou les crée) et que Tesseract répond. Sinon, elle affiche un message clair plutôt qu'une erreur technique.

## 8. Formats de stockage

- `definitions/*.yaml` : un fichier par sorte, une liste d'éléments, textes entre guillemets (§9.3 de l'analyse).
- `analyses/<sha256>.json` : chemin du fichier dans l'inbox, empreinte, statut (en attente, extrait, erreur), `ExtractedText`, `UserChoices`, date d'extraction.
- `usage.json` : par identifiant de définition, date de création, date de dernière utilisation, nombre d'utilisations.
- Chaque fichier JSON porte un champ `version` de format, pour pouvoir le faire évoluer.

## 9. Tests

| Niveau | Cible | Outils |
|---|---|---|
| Unitaire | tout `core` : normalisation, slugification, dates (tests paramétrés par tableau de cas), expressions, détection, nommage | JUnit 5, AssertJ |
| Intégration | adaptateurs YAML et JSON, scan et validation sur dossiers temporaires, Tesseract sur des images générées pendant le test à partir de textes fictifs | JUnit 5, `@TempDir` |
| Web | quelques tests des contrôleurs et des fragments htmx | Spring MVC test |
| Architecture | règles de dépendance du §3 | Spring Modulith ou ArchUnit |

Toutes les données de test sont **fictives**. Aucun vrai document dans le dépôt. Les tests qui demandent Tesseract sont marqués et peuvent être exclus si l'outil est absent.

## 10. Déploiement

- **Local** : `./gradlew bootRun`, Tesseract installé avec les langues `fra`, `nld`, `eng` (`brew install tesseract tesseract-lang`). Port dynamique (`server.port=0`), navigateur ouvert automatiquement au démarrage.
- **Docker** : image avec un JRE 25 et `tesseract-ocr` avec les paquets de langues `fra`, `nld`, `eng`. Trois volumes (inbox, archive, données). Aucun port publié. Labels Traefik : routeur sur `paperwork.home.<domaine>`, TLS, middleware `basicAuth` (identifiant/mot de passe partagés par le foyer, hash généré avec `htpasswd` ou `openssl passwd -apr1`). Dans le conteneur, l'application écoute sur `0.0.0.0` (`SERVER_ADDRESS`), puisque seul Traefik peut la joindre. Jamais de navigateur, pas de verrou d'instance unique (l'orchestrateur garantit déjà une instance par conteneur).
- **Paquet natif Mac/Windows** : `.dmg`/`.msi` produits par `jpackage` (tâche Gradle `jpackage`, icônes dans `packaging/`), même profil que le local (port dynamique, navigateur ouvert automatiquement), avec en plus un verrou d'instance unique (D9) puisqu'un second lancement ne peut pas connaître le port choisi par l'OS autrement qu'en le lisant quelque part. Pas d'icône dans le Dock (`-Dapple.awt.UIElement=true`) : une icône dans la barre d'état système (menu bar Mac / tray Windows, `TrayIconSupport`) est la seule surface d'interaction, avec « Ouvrir » et « Quitter » - recliquer l'icône de l'app ne relance pas de nouveau processus sur macOS (contrairement à Windows), donc ne rouvre pas le navigateur par ce biais.
- **CI/CD (GitHub Actions)** : l'image Docker est construite et publiée sur GHCR (`ghcr.io/lafarer/paperwork`) automatiquement à chaque push sur `main` (`amd64`, tag `:latest`) ; une variante `arm64` (tag `:arm64`, pour des NAS ARM type Synology/QNAP) se construit uniquement sur déclenchement manuel, pour ne pas ralentir le flux normal. Les installeurs `.dmg`/`.msi` sont produits par la même CI sur un tag `v*` (ou déclenchement manuel) et attachés à une Release GitHub. Le déploiement effectif sur le NAS (Traefik, domaine, volumes réels) reste une étape manuelle, propre à l'infra de chacun, hors du dépôt.

## 11. Décisions

| # | Décision | Raison |
|---|---|---|
| D1 | Cœur pur, ports limités, packages par fonctionnalité | la valeur est dans la logique de classement, qu'on veut tester facilement, sans cérémonie inutile |
| D2 | Pas de base de données | peu de définitions, une seule instance, fichiers lisibles et sauvegardables |
| D3 | Document identifié par l'empreinte SHA-256 de son contenu | un fichier remplacé est un nouveau document, les doublons sont détectés |
| D4 | Extraction conservée, détection recalculée à la demande | la détection est toujours à jour, sans état à synchroniser |
| D5 | Scan périodique de l'inbox (délai configurable), pas de `WatchService` | fiabilité sur les volumes montés depuis le NAS |
| D6 | Tesseract en processus externe, avec délai maximal et file bornée | isolation, un OCR bloqué ne bloque pas l'application |
| D7 | Positions des mots normalisées entre 0 et 1 et surlignage calculé par le serveur | même traitement pour les PDF à couche texte et les images |
| D8 | Écritures atomiques et sérialisées, verrou d'archivage | ne jamais perdre ni écraser un fichier |
| D9 | Instance unique du paquet natif garantie par un verrou de fichier (`FileLock` sur `PAPERWORK_DATA/paperwork.lock`), actif uniquement hors profil `prod` et hors Spring DevTools ; un second lancement lit le port dans ce fichier et ouvre le navigateur dessus plutôt que de démarrer un second contexte | le port est choisi par l'OS (dynamique), un second lancement ne peut pas le deviner autrement ; en conteneur, l'orchestrateur garantit déjà une seule instance, le verrou n'apporterait rien |
| D10 | Couche texte PDF jugée illisible (heuristique d'alternances lettre/chiffre dans les mots, `GarbledTextDetector`) traitée comme absente, fallback OCR | certains PDF scannés portent déjà une couche OCR historique de mauvaise qualité (colonnes mélangées) ; sans cette détection, elle était relue telle quelle indéfiniment, même après « Ré-analyser » |
