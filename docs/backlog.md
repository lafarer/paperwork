---
date: 2026-11-30
tags: [paperwork, backlog]
---

# Backlog de Paperwork

Tranches verticales issues de `docs/Analyse fonctionnelle.md` §12, dans l'ordre où elles seront faites. Chaque tranche va du domaine jusqu'à l'écran. On n'en commence une que si la précédente est validée.

Remarque sur l'ordre : la tranche 3 (Validation) arrive avant les types, les dates et les tags. C'est voulu (§2.5 : aucune définition n'est nécessaire pour archiver le premier document) — tant que les tranches 4, 6 et 7 ne sont pas faites, le nom et le chemin se calculent avec une date saisie à la main et sans type ni tag, en repli systématique vers `divers/a-classer/`.

## Tranche 1 — Inbox

**Statut :** faite.

**Objectif :** voir les documents déposés dans l'inbox, les prévisualiser et les supprimer.

**Inclus :** parcours récursif périodique, fichiers et dossiers ignorés (`PAPERWORK_INBOX_IGNORE`), attente de stabilité avant prise en compte, liste des documents, prévisualisation brute (PDF via pdf.js, image via `<img>`, sans surlignage), suppression après confirmation.

**Exclus :** extraction de texte et OCR (tranche 2), validation et archivage (tranche 3), surlignage (tranche 8), filtres et validation groupée (tranche 9).

**Sections concernées :** analyse §5.1, §6.1, §9.1 ; architecture §6.1.

**Résultat démontrable :** je dépose un fichier dans l'inbox, il apparaît dans la liste après le délai de stabilité, je peux le prévisualiser et le supprimer.

## Tranche 2 — Extraction

**Statut :** faite.

**Objectif :** extraire automatiquement le texte de chaque document en arrière-plan.

**Inclus :** file d'attente bornée avec nombre de workers réglable (`PAPERWORK_OCR_WORKERS`), couche texte PDF (PDFBox) puis OCR Tesseract en repli, texte normalisé et sa correspondance avec le texte original, écriture atomique dans `analyses/<sha256>.json`, avancement affiché dans l'inbox, action « ré-analyser ».

**Exclus :** toute détection (type, tags, dates, règles — tranches 4 à 7), affichage du surlignage (tranche 8).

**Sections concernées :** analyse §5.2, §9.4 ; architecture §6.2, §8.

**Résultat démontrable :** un document déposé passe de « en attente » à « extrait », avec l'avancement global affiché (« 312 sur 450 analysés ») ; je peux déclencher une ré-analyse.

## Tranche 3 — Validation

**Statut :** faite.

**Objectif :** déplacer un document de l'inbox vers l'archive sans jamais écraser un fichier existant.

**Inclus :** repli systématique vers `divers/a-classer/`, nom par défaut calculé à partir d'une date saisie à la main (pas encore de type ni de tag), slugification, suffixe `_2`/`_3`, création des dossiers, déplacement atomique (ou copie, vérification de la taille et de l'empreinte, puis suppression de l'original si systèmes de fichiers différents), verrou d'archivage, suppression du sous-dossier d'inbox s'il devient vide.

**Exclus :** proposition automatique de type, tags, date ou règle (tranches 4 à 7) ; mise à jour des statistiques d'utilisation (pas de définitions à ce stade).

**Sections concernées :** analyse §2 (principes 1 et 2), §4, §6.2 (action Valider) ; architecture §4.4, §6.4, D3, D8.

**Résultat démontrable :** je saisis une date à la main, je valide un document, il est déplacé dans `archive/divers/a-classer/` avec un nom slugifié ; si je valide un second document qui donnerait le même nom, le suffixe `_2` est ajouté.

## Tranche 4 — Types

**Statut :** faite.

**Objectif :** reconnaître automatiquement le type d'un document et le proposer dans la review.

**Inclus :** définition d'un type (nom, mots-clés, actif), détection par mots-clés dans le texte normalisé, présélection du type le plus trouvé, choix parmi les types trouvés ou saisie/création d'un nouveau type dans la review, choix conservé lors d'un recalcul.

**Exclus :** règles (tranche 5), tags (tranche 7), dates (tranche 6), page de gestion dédiée (tranche 10).

**Sections concernées :** analyse §3.1, §3.6, §5.3 (étape 1), §5.4, §6.2 ; architecture §4.1, §4.2.

**Résultat démontrable :** je crée un type « Facture » avec le mot-clé « facture » ; un document contenant ce mot le propose automatiquement comme type dans la review, et le nom archivé l'inclut.

## Tranche 5 — Règles sans tags

**Statut :** faite.

**Objectif :** appliquer une règle pour calculer automatiquement le nom et le chemin d'archivage, sans dépendre de tags.

**Inclus :** définition d'une règle (nom, type, contient, chemin, nom de fichier, actif), texte fixe écrit en dur (contrats, employeurs), évaluation des règles actives, présélection si une seule convient, choix dans la review si plusieurs conviennent, repli vers `divers/a-classer/` si aucune, création d'une règle depuis la review préremplie avec test sur le reste de l'inbox.

**Exclus :** tags précis et valeurs de catégorie (`{personne}`, `{habitation}`...) dans les conditions ou le chemin (tranche 7), libellé de date préféré avec effet visible (tranche 6), page de gestion dédiée (tranche 10).

**Sections concernées :** analyse §3.4, §3.5, §5.3 (étape 4), §6.2 (créer une règle) ; architecture §4.1 (`Rule`), §4.2 (`Detector`).

**Résultat démontrable :** je crée une règle « Eau SWDE » (type Facture, contient « swde », chemin `divers/eau/`) ; un document correspondant est archivé dans ce chemin sans que j'aie à le saisir.

## Tranche 6 — Dates

**Statut :** faite.

**Objectif :** détecter les dates d'un document et choisir celle à utiliser.

**Inclus :** reconnaissance des formats de dates (§7 de l'analyse), libellés, présélection (libellé préféré de la règle choisie, sinon libellé d'émission, sinon première date du document), choix parmi les dates trouvées via une liste, ou saisie manuelle.

**Exclus :** sélection par clic sur une date surlignée dans la prévisualisation (tranche 8, qui dépend du surlignage).

**Sections concernées :** analyse §7, §5.3 (étape 3), §6.2 (choix date) ; architecture §4.2.

**Résultat démontrable :** pour un document contenant plusieurs dates, je vois la liste des dates trouvées avec leur libellé, une est présélectionnée, et le nom archivé utilise la date choisie.

## Tranche 7 — Catégories et tags

**Statut :** faite.

**Objectif :** reconnaître des tags concrets (personnes, habitations, véhicules, comptes, émetteurs) et les utiliser dans les règles.

**Inclus :** définition d'une catégorie (nom, couleur, actif), définition d'un tag (identifiant stable, nom, catégorie, valeurs de recherche, actif), détection par valeurs de recherche, présélection si un seul tag trouvé par catégorie, choix si plusieurs, saisie libre avec option « créer un tag », « tags précis » et valeurs de catégorie (`{personne}`, `{habitation}`...) dans les règles, valeurs demandées.

**Exclus :** couleur de surlignage effective dans la prévisualisation (tranche 8), page de gestion dédiée (tranche 10).

**Sections concernées :** analyse §3.2, §3.3, §3.4 (tags précis, valeurs demandées), §4.3, §5.3 (étape 2), §6.2 ; architecture §4.1.

**Résultat démontrable :** je crée une catégorie « habitation » et un tag « Rue de la Paix » ; une règle utilisant `{habitation}` archive le document dans `habitations/rue-de-la-paix/...` avec le tag retenu automatiquement.

## Tranche 8 — Surlignage et clic sur une date

**Statut :** faite.

**Objectif :** voir dans la prévisualisation où les éléments détectés ont été trouvés, et sélectionner une date en cliquant dessus.

**Inclus :** surlignage des mots-clés de type, des tags (couleur de la catégorie), des dates ; légende pour afficher ou masquer chaque couleur ; clic sur une date surlignée pour la sélectionner.

**Exclus :** toute nouvelle règle de détection — uniquement l'affichage de ce qui existe déjà.

**Sections concernées :** analyse §6.2 ; architecture §4.3, §6.3, D7.

**Résultat démontrable :** dans la review, je vois le type, les tags et les dates surlignés en couleur dans le document, avec une légende, et cliquer sur une date la sélectionne.

## Tranche 9 — Filtres de l'inbox et validation groupée

**Statut :** faite.

**Objectif :** traiter plusieurs documents de l'inbox à la suite.

**Inclus :** filtre « prêts », filtre par règle, filtre par type, filtre « non supportés » ; sélection de plusieurs documents, aperçu des noms et chemins avant confirmation, validation groupée, possibilité de décocher un document avant de confirmer.

**Exclus :** rien de nouveau en détection ou en archivage unitaire (déjà couvert par les tranches 3 à 7).

**Sections concernées :** analyse §6.1 (filtres, validation groupée) ; architecture §6.4.

**Résultat démontrable :** je filtre l'inbox sur « prêts », je coche dix documents, je vois la liste des noms et chemins proposés, je décoche un document douteux, puis je valide le reste en une fois.

## Tranche 10 — Pages de gestion des définitions

**Statut :** faite.

**Objectif :** gérer les types, catégories, tags et règles depuis des pages dédiées, indépendamment de la review.

**Inclus :** lister, créer, modifier, désactiver, réactiver, supprimer chaque sorte de définition ; affichage de la date de création, de la date de dernière utilisation et du nombre d'utilisations, tri par dernière utilisation, signalement des définitions jamais utilisées ; avertissement et proposition de désactivation lors de la suppression d'un tag cité par une règle ; suppression des statistiques avec la définition ; voir les documents de l'inbox correspondant à une règle ou un tag.

**Exclus :** rien — tranche de clôture fonctionnelle, le déploiement reste en tranche 11.

**Sections concernées :** analyse §3.7, §6.3 ; architecture §5 (`UsageStore`), §8.

**Résultat démontrable :** je vois la liste des règles triée par dernière utilisation, je désactive une règle jamais utilisée, je tente de supprimer un tag cité par une règle et l'application me propose de le désactiver à la place.

## Tranche 11 — Déploiement Docker

**Statut :** à faire.

**Objectif :** faire tourner l'application sur le NAS, accessible uniquement depuis le réseau local.

**Inclus :** image Docker (JRE 25 + Tesseract avec les langues fra/nld/eng), trois volumes (inbox, archive, données), aucun port publié, labels Traefik (routeur, TLS Let's Encrypt, middleware `ipAllowList`), écoute sur `0.0.0.0` dans le conteneur. L'image est déjà construite et publiée automatiquement sur GHCR par la CI (architecture §10) ; reste le déploiement réel sur le NAS (Traefik, domaine, volumes) pour clore la tranche.

**Exclus :** comptes utilisateurs, accès depuis l'extérieur du réseau local.

**Sections concernées :** analyse §10 ; architecture §10.

**Résultat démontrable :** l'application est accessible sur `paperwork.home.<domaine>` depuis le réseau local, l'inbox est partagée en écriture et l'archive en lecture seule pour la famille.
