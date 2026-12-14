# Paperwork

Application qui classe, renomme et range la paperasse d'un foyer : inbox → review → archive.

Mono-utilisateur, une seule instance, sans base de données (définitions en YAML, analyses en
fichiers JSON). Extraction de texte PDF via PDFBox, OCR via Tesseract (processus externe).

Voir `docs/analyse-fonctionnelle.md` (besoin, règles métier) et `docs/architecture.md`
(structure du code, décisions techniques) pour le détail.

## Lancer en local

```bash
./gradlew bootRun
```

Prérequis : Java 25, Tesseract installé avec les langues utilisées
(`brew install tesseract tesseract-lang` sur Mac). Port dynamique choisi par l'OS, navigateur
ouvert automatiquement au démarrage.

## Variables d'environnement

| Variable | Défaut | Rôle |
|---|---|---|
| `PAPERWORK_INBOX` | `~/paperwork/inbox` | dossier scanné pour les nouveaux documents |
| `PAPERWORK_ARCHIVE` | `~/paperwork/archive` | dossier de rangement final |
| `PAPERWORK_DATA` | `~/.paperwork` | définitions (YAML), analyses et statistiques (JSON), jamais dans le dépôt |
| `PAPERWORK_INBOX_IGNORE` | `.*, ._*, @eaDir, #recycle, Thumbs.db, desktop.ini` | motifs de chemins ignorés dans l'inbox |
| `PAPERWORK_INBOX_SCAN_DELAY` | 5 s | intervalle entre deux scans de l'inbox |
| `PAPERWORK_INBOX_STABLE_DELAY` | 5 s | délai sans changement de taille/date avant de considérer un fichier stable |
| `PAPERWORK_FALLBACK_PATH` | `divers/a-classer` | sous-dossier de l'archive utilisé quand le classement est incomplet |
| `PAPERWORK_OCR_WORKERS` | 2 | nombre de workers (threads virtuels) traitant la file d'extraction |
| `PAPERWORK_OCR_TIMEOUT` | 120 s | délai maximal d'un appel Tesseract avant échec |
| `PAPERWORK_TESSERACT_COMMAND` | `tesseract` | commande/chemin de l'exécutable Tesseract |
| `PAPERWORK_TESSERACT_LANGUAGES` | `fra+nld+eng` | langues passées à Tesseract |
| `PAPERWORK_TESSERACT_CHECK_DELAY` | 5 min | intervalle entre deux vérifications de la disponibilité de Tesseract |
| `SERVER_ADDRESS` | `127.0.0.1` | adresse d'écoute (`0.0.0.0` en conteneur) |

Au démarrage, l'application vérifie que les dossiers existent (ou les crée) et que Tesseract
répond ; sinon elle affiche un message clair plutôt qu'une erreur technique.

## Docker / NAS

Image publiée sur `ghcr.io/lafarer/paperwork` (`:latest` pour `amd64`, `:arm64` pour les NAS
ARM type Synology/QNAP, construite sur déclenchement manuel).

Trois volumes à monter : inbox, archive, données (`PAPERWORK_DATA`). Aucun port n'est publié
par défaut : l'image est pensée pour être jointe par un reverse proxy (Traefik) sur le même
réseau Docker, pas exposée directement.

```yaml
services:
  paperwork:
    image: ghcr.io/lafarer/paperwork:latest
    environment:
      SPRING_PROFILES_ACTIVE: prod
      SERVER_ADDRESS: 0.0.0.0
      PAPERWORK_INBOX: /inbox
      PAPERWORK_ARCHIVE: /archive
      PAPERWORK_DATA: /data
    volumes:
      - /volume1/paperwork/inbox:/inbox
      - /volume1/paperwork/archive:/archive
      - /volume1/paperwork/data:/data
    restart: unless-stopped
    # Pas de port publié : seul Traefik (même réseau Docker) doit joindre le service.
    # labels:
    #   - "traefik.enable=true"
    #   - "traefik.http.routers.paperwork.rule=Host(`paperwork.home.<domaine>`)"
    #   - "traefik.http.routers.paperwork.tls=true"
    #   - "traefik.http.routers.paperwork.middlewares=paperwork-auth@docker"
    #   - "traefik.http.middlewares.paperwork-auth.basicauth.users=eric:$$apr1$$xxxxxxxx$$yyyyyyyyyyyyyyyyyyyyyy"
    #   - "traefik.http.services.paperwork.loadbalancer.server.port=8000"
```

Adapter les chemins `/volume1/...` à l'emplacement réel des dossiers sur le NAS. Le fichier
`docker-compose.yml` à la racine du dépôt utilise des variables d'environnement
(`PAPERWORK_INBOX_PATH`, `PAPERWORK_ARCHIVE_PATH`, `PAPERWORK_DATA_PATH`) à la place de chemins
en dur, pratique pour un `.env` local.

L'accès est protégé par Basic Auth (un identifiant/mot de passe partagé par le foyer), pas de
comptes individuels. Générer le hash du mot de passe à coller dans le label `basicauth.users`
(format `utilisateur:hash`) :

```bash
htpasswd -nb <utilisateur> <mot-de-passe>
```

Sans `htpasswd` installé : `openssl passwd -apr1 <mot-de-passe>` produit un hash compatible (il
faut alors composer soi-même `utilisateur:hash`). Dans un label `docker-compose.yml`, chaque `$`
du hash doit être doublé (`$$`), sinon Compose tente de l'interpréter comme une variable.

## Paquet natif (Mac/Windows)

`.dmg`/`.msi` produits par `jpackage` (tâche Gradle `jpackage`), publiés en Release GitHub sur
tag `v*`. Icône dans la barre d'état système (pas d'icône dans le Dock), verrou d'instance
unique.

## Tests

```bash
./gradlew test
```

Données de test uniquement fictives : jamais de vrai document, nom, adresse, plaque ou numéro
de contrat dans le dépôt.
