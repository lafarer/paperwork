---
date: 2026-11-30
tags: [paperwork, analyse-fonctionnelle]
---

# Analyse fonctionnelle de Paperwork

Toutes les données des exemples sont fictives.

## 1. Objectif et périmètre

Paperwork classe, renomme et range dans une arborescence la paperasse d'un foyer (PDF, scans, photos). Les documents arrivent dans une **inbox**. Chacun est validé dans une **review**, puis déplacé dans l'**archive**. À partir de là, l'application ne s'en occupe plus.

**Dans l'application :**
- l'inbox et la review des documents, y compris la validation groupée ;
- la gestion des définitions : types, catégories de tags, tags, règles.

**Hors de l'application :**
- consultation et recherche de l'archive (elles passent par le dossier partagé du NAS) ;
- comptes utilisateurs, historique, base de données.

L'application servira aussi à **reprendre l'historique** : les anciens documents (habitations, véhicules et employeurs passés compris) passeront par l'inbox, ce qui permettra de tester les règles et de normaliser l'archive.

## 2. Principes

1. **Rien n'est déplacé sans validation.**
2. **Rien n'est jamais perdu ni écrasé** : si le nom existe déjà, on ajoute le suffixe `_2`, `_3`, etc.
3. **Le chemin est décidé uniquement par une règle.** Un type ou un tag ne fait que reconnaître et fournir une valeur. Il n'a ni domaine par défaut, ni catégorie, ni lien vers autre chose.
4. **Une règle se lit seule** : en la lisant, on sait quel nom et quel chemin elle donne.
5. **Aucune définition n'est nécessaire pour archiver le premier document.** Les définitions naissent au fil des reviews.
6. **L'application propose, l'utilisateur tranche.** Quand il n'y a qu'un seul candidat, il est présélectionné. Quand il y en a plusieurs, l'utilisateur choisit. Quand il n'y en a aucun, l'utilisateur saisit ou crée.
7. **Un choix fait à la main n'est jamais écrasé** par un recalcul.

## 3. Concepts

| Concept | Rôle | Exemple |
|---|---|---|
| **Type** | Ce qu'est le document, d'après sa forme | Facture, Fiche de paie, Avis d'échéance |
| **Catégorie de tag** | Une sorte de tag | personne, habitation, véhicule, compte, émetteur |
| **Tag** | Une chose concrète, reconnue dans le texte, qui fournit un nom de dossier | `Jean`, `Rue de la Paix`, `Kia EV6`, `Engie` |
| **Règle** | Dit, pour un cas, quel chemin et quel nom donner | Fiche de paie + « Acme » → `personnes/{personne}/travail/acme/...` |

### 3.1 Type

- **Nom** (par exemple « Fiche de paie », qui donne `fiche-de-paie` dans les noms) ;
- **mots-clés** : le type est reconnu si l'un d'eux est trouvé (« facture », « factuur », « invoice ») ;
- **actif** : oui ou non.

Un type se reconnaît à sa forme, sans connaître l'expéditeur. « Facture » est un type. « Facture d'eau » n'en est pas un : l'eau se distingue dans la règle.

### 3.2 Catégorie de tag

- **Nom** : il devient le nom de la variable dans les chemins (`{vehicule}`) ;
- **couleur** de surlignage dans la prévisualisation ;
- **actif** : oui ou non.

Catégories de départ : personne, habitation, véhicule, compte, émetteur.

### 3.3 Tag

- **Identifiant stable** : les règles désignent le tag par cet identifiant, donc un renommage ne casse rien ;
- **nom** : sa forme slugifiée sert dans les chemins (`Kia EV6` → `kia-ev6`) ;
- **catégorie** ;
- **valeurs de recherche** : une expression « contient » (voir 3.5). Exemple pour `Rue de la Paix` : contient « rue de la paix » **et** « bruxelles » ;
- **actif** : oui ou non.

Les tags servent aux sujets (personnes, habitations, véhicules, comptes), actuels et passés, et aux quelques émetteurs dont le nom apparaît dans un chemin ou qu'une règle doit désigner. Ils ne servent ni aux domaines, ni aux catégories, ni aux contrats.

### 3.4 Règle

- **Nom** (par exemple « Fiches de paie Acme ») ;
- **conditions** (toutes doivent être vraies) :
  - **types** (un ou plusieurs) : la règle s'applique dès que le document a l'un de ces types — utile pour éviter de dupliquer la même règle (même chemin, même nom) quand plusieurs types doivent aboutir au même endroit (par exemple une facture et un avis d'échéance du même fournisseur). `{type}` dans le chemin ou le nom désigne toujours le type effectivement retenu pour le document, pas un type particulier parmi ceux de la règle ;
  - **contient** (facultatif) : une expression « contient » (voir 3.5). La plupart des règles s'en passent : type et catégories demandées suffisent à les distinguer. Utile pour le cas plus rare où c'est la nature du document, et non son sujet, qui distingue deux règles du même type et du même émetteur (par exemple une facture d'électricité classique d'une facture de recharge de véhicule, toutes deux émises par le même fournisseur) ;
  - **catégories demandées** : les catégories utilisées dans le chemin ou le nom (`{personne}`, `{vehicule}`). Entre plusieurs règles qui conviennent par ailleurs (même type, même « contient »), seules celles dont chaque catégorie demandée a une valeur résolue (tag retenu ou texte libre) restent candidates — c'est ce qui distingue, par exemple, une facture pour un véhicule d'une facture pour une habitation. Une règle seule n'est jamais écartée pour autant : si aucun tag de sa catégorie n'est retenu, la review demande la valeur plutôt que d'écarter la règle d'emblée ;
- **chemin** : modèle avec du texte fixe et des valeurs ;
- **nom** (facultatif) : remplace le modèle par défaut ;
- **libellé de date préféré** (facultatif) : oriente la présélection de la date, par exemple « Période du » ;
- **actif** : oui ou non.

Les contrats et les employeurs s'écrivent en dur dans la règle (`rc-familiale-xyz`, `acme`). Pas besoin de tag pour eux.

### 3.5 Expression « contient »

Une liste d'alternatives (« l'un de »). Chaque alternative est une liste de textes qui doivent tous être présents (« tous »).

> l'un de : [« engie »], [« electrabel »]
> tous : [« engie », « borne de recharge »]

Dans la review et la page de gestion, un choix simple « tous »/« l'un de » s'applique à toute la
liste de textes saisie (virgule-séparée) : soit une seule alternative qui les exige tous, soit une
alternative par texte. Le mélange des deux (plusieurs alternatives, chacune avec plusieurs textes)
reste possible mais seulement en modifiant le fichier YAML à la main.

Pour l'instant, ni « ne contient pas » ni expressions régulières (voir 13).

### 3.6 Normalisation du texte

Toute comparaison (mots-clés des types, valeurs des tags, conditions des règles) se fait sur un texte normalisé : sans accents ni diacritiques, en minuscules, sans apostrophes ni ponctuation, avec les espaces et retours à la ligne multiples réduits à un seul espace. Ainsi, « ÉLECTRICITÉ » et « electricite » sont équivalents.

### 3.7 Statistiques d'utilisation

Pour chaque type, catégorie, tag et règle, on garde :
- la **date de création** ;
- la **date de dernière utilisation** (dernier archivage où il a servi) ;
- le **nombre d'utilisations**.

Elles servent à repérer les définitions jamais ou peu utilisées. Elles sont stockées à part des définitions (voir 9), pour que les fichiers de définitions ne soient pas réécrits à chaque archivage.

**Réinitialiser** une définition remet sa date de dernière utilisation et son nombre d'utilisations à zéro (la date de création est conservée). Possible à trois niveaux, toujours avec confirmation :
- **par élément**, depuis son écran liste ou son écran détail ;
- **par sorte**, une action « Réinitialiser toutes les statistiques » sur chaque écran liste (types, catégories, tags, règles), au même endroit que « Créer... » ;
- **toutes sortes confondues**, une action du même nom sur l'écran inbox.

Réinitialiser une **catégorie** réinitialise aussi tous ses tags : une statistique de tag n'a plus de sens si on considère sa catégorie comme inutilisée. La confirmation le précise explicitement.

## 4. Nom et chemin

### 4.1 Slugification

Chaque partie d'un nom ou d'un chemin est slugifiée, qu'elle vienne d'un tag, d'une saisie ou d'un texte fixe de la règle :
- minuscules, sans accents ni diacritiques ;
- tout ce qui n'est ni une lettre ni un chiffre devient un tiret, y compris les espaces et les underscores ;
- tirets répétés réduits à un seul, tirets de début et de fin retirés.

| Valeur | Partie |
|---|---|
| `RC Familiale` | `rc-familiale` |
| `Garage Dupont & Fils` | `garage-dupont-fils` |
| `Électricité – Été` | `electricite-ete` |

### 4.2 Nom de fichier

- **Modèle par défaut** : `{date}_{type}_{emetteur}`, par exemple `2026-10-15_facture_engie.pdf`.
- **Séparateur entre parties** : l'underscore, qui n'apparaît donc jamais dans une partie.
- **Date** : toujours `aaaa-mm-jj`. Si le jour est inconnu, on met `01`.
- **Partie vide** (valeur facultative absente) : la partie et son underscore sont retirés.
- **Doublon** : suffixe `_2`, `_3`, etc. en dernière position (`2026-10-15_facture_engie_2.pdf`).
- **Extension** : celle du fichier d'origine, en minuscules. Le fichier est archivé tel quel, sans conversion.
- **Override** : une règle peut donner son propre modèle, par exemple `{date}_assurance_rc-familiale-xyz`.

### 4.3 Valeurs utilisables

| Valeur | Origine |
|---|---|
| `{date}` / `{datum}` | date retenue dans la review (`aaaa-mm-jj`) |
| `{annee}` / `{year}` / `{jaar}` | année de `{date}` (`aaaa`) |
| `{annee-1}` / `{year-1}` / `{jaar-1}` | année précédant celle de `{date}` (`aaaa`) |
| `{annee+1}` / `{year+1}` / `{jaar+1}` | année suivant celle de `{date}` (`aaaa`) |
| `{mois}` / `{month}` / `{maand}` | mois de `{date}` (`mm`) |
| `{jour}` / `{day}` / `{dag}` | jour de `{date}` (`jj`) |
| `{type}` | type retenu |
| `{emetteur}`, `{personne}`, `{habitation}`, `{vehicule}`, `{compte}`, ou toute autre catégorie | tag retenu, ou valeur saisie dans la review |
| texte fixe | écrit dans la règle |

Le nom du token est le nom de la catégorie **slugifiée** (voir 4.1) : une catégorie nommée « Émetteur » ou « Véhicule » se référence par `{emetteur}` ou `{vehicule}`, jamais avec la casse ou les accents d'origine, ni avec un caractère diacritique.

Les tokens de date sont les seuls à avoir plusieurs orthographes équivalentes, une par langue de l'application (français, anglais, néerlandais) : une règle peut écrire `{annee}`, `{year}` ou `{jaar}`, au choix, le résultat est identique. Les tokens de catégorie, eux, n'ont qu'une seule orthographe : celle du nom de la catégorie slugifiée, qui vient de l'utilisateur.

Une valeur obligatoire qui manque est demandée dans la review. Une valeur saisie peut être transformée en tag : on indique alors sa catégorie et ses valeurs de recherche.

### 4.4 Arborescence de référence

Les variables sont les catégories de tags. Les contrats et les employeurs sont écrits en dur dans les règles.

```
archive/
├── personnes/{personne}/
│   ├── identite/  sante/  scolarite/  pension/
│   ├── travail/<employeur>/contrats/
│   ├── travail/<employeur>/fiches-de-paie/{annee}/
│   ├── abonnements/{emetteur}/
│   └── assurances/<type>-<contrat>/
├── habitations/{habitation}/
│   ├── acquisition-bail/  eau/  taxes/
│   ├── assurances/<type>-<contrat>/
│   ├── energie/{emetteur}/
│   ├── abonnements/{emetteur}/
│   └── travaux-entretien/{annee}/
├── vehicules/{vehicule}/
│   ├── achat/  controle-technique/  taxes/
│   ├── assurances/<type>-<contrat>/
│   └── entretien/{annee}/
├── comptes/{compte}/
│   ├── contrats/  courriers/
│   ├── releves/{annee}/
│   └── assurances/<type>-<contrat>/
└── divers/
    ├── impots/{annee}/
    ├── assurances/<type>-<contrat>/
    ├── abonnements/{emetteur}/
    ├── achats-garanties/  administratif/
    └── a-classer/
```

`<...>` désigne un texte fixe écrit dans la règle.

## 5. Traitement d'un document

Le traitement se fait en deux temps : une **extraction** lente et conservée, puis une **détection** rapide et recalculée à la demande.

### 5.1 Arrivée dans l'inbox

- L'inbox est parcourue **récursivement** : chaque fichier, à quelque niveau qu'il soit, est un document indépendant.
- Les fichiers et dossiers techniques sont **ignorés** (paramètre `PAPERWORK_INBOX_IGNORE`, voir 9.1). Ils n'apparaissent pas dans l'inbox.
- Un fichier n'est pris en compte que lorsque sa **taille est stable** depuis quelques secondes, pour ne pas lire un fichier en cours de copie.
- Un fichier d'un format non supporté apparaît comme « non supporté », avec la raison. Pour un HEIC : régler l'iPhone sur « Le plus compatible » ou utiliser le scanner de documents.

### 5.2 Extraction (worker)

Les extractions passent par une **file d'attente en arrière-plan**, dans l'ordre d'arrivée, avec un nombre d'extractions simultanées réglable (`PAPERWORK_OCR_WORKERS`).

Pour chaque document :
- couche texte du PDF si elle existe **et semble fiable**, sinon OCR Tesseract (français, néerlandais, anglais) ;
- position de chaque mot ;
- texte normalisé et sa correspondance avec le texte original (pour le surlignage).

Certains PDF scannés par un logiciel tiers portent déjà une couche texte, issue d'un OCR fait à l'époque, parfois de mauvaise qualité (colonnes mélangées, mots fusionnés). Une telle couche est détectée et traitée comme absente : l'extraction bascule sur l'OCR normal plutôt que de reproduire indéfiniment le même texte illisible, y compris après « Ré-analyser ».

Le résultat est écrit dans `PAPERWORK_DATA/analyses/`, indexé par l'empreinte du contenu du fichier. Il ne change plus, sauf si on demande « ré-analyser ». Un fichier remplacé dans l'inbox a une autre empreinte : c'est un nouveau document, extrait automatiquement.

### 5.3 Détection (à la demande)

Calculée en mémoire à partir du texte extrait et des définitions actuelles. Jamais conservée.

1. **Type** : on cherche les mots-clés de chaque type actif. Le type qui en a le plus est présélectionné. Les autres types trouvés sont proposés.
2. **Tags** : on cherche les valeurs de chaque tag actif. Pour chaque catégorie, un seul tag trouvé est retenu automatiquement. Si plusieurs sont trouvés, aucun n'est retenu et l'utilisateur choisit.
3. **Dates** : toutes les dates sont relevées avec leur libellé (voir 7). Une est présélectionnée.
4. **Règles** : on évalue chaque règle active avec le type et les tags retenus. Une seule règle valide est présélectionnée. Si plusieurs sont valides, aucune ne l'est et l'utilisateur choisit. Si aucune n'est valide, on propose le repli `divers/a-classer/` avec le nom par défaut.
5. **Nom et chemin** proposés.

La détection est donc **toujours à jour** : après la création ou la modification d'un type, d'une catégorie, d'un tag ou d'une règle, toute l'inbox reflète immédiatement les nouvelles définitions, sans refaire l'OCR.

### 5.4 Choix de l'utilisateur

Les choix faits dans la review (type, tags, date, règle, valeurs saisies) sont **enregistrés avec l'analyse du document**. Ils survivent à « laisser en attente » et à un redémarrage. Ils **priment sur la détection** : un recalcul ne les écrase jamais. Le bouton « revenir aux propositions » les efface. Quand le type ou les tags changent, les règles sont réévaluées en tenant compte des choix.

## 6. Écrans

### 6.1 Inbox

La liste des documents en attente. Pour chacun : son sous-dossier éventuel, le nom et le chemin proposés, ou l'indication de ce qui manque (règle à choisir, valeur à saisir). Un document en cours d'extraction est signalé comme tel, et l'avancement global est affiché (« 312 sur 450 analysés »). Un document déjà extrait peut être traité sans attendre les autres. Quand aucune règle active ne correspond, mais qu'une règle désactivée aurait correspondu (même type, mêmes catégories demandées), un avertissement la signale par son nom plutôt que de laisser le document tomber silencieusement dans le repli par défaut.

**Filtres :**
- **« prêts »** : une seule règle valide, toutes les valeurs présentes, un seul type, une date présélectionnée ;
- par **règle** et par **type**, pour traiter à la suite tous les documents d'une même sorte ;
- **non supportés**.

**Validation groupée :** on coche une partie ou la totalité des documents, puis « Valider la sélection ». Avant de confirmer, on voit la liste des noms et chemins qui seront créés, et on peut décocher ce qui ne va pas.

### 6.2 Review d'un document

**Prévisualisation** du document avec surlignage :
- mots-clés du type ;
- tags trouvés, dans la couleur de leur catégorie ;
- dates trouvées ;
- une légende pour afficher ou masquer chaque couleur.

Un clic sur une date surlignée la sélectionne.

**Choix**, chacun présélectionné quand il n'y a qu'un candidat :
- **type** : parmi ceux trouvés, ou n'importe quel autre, ou un nouveau ; une fois une règle choisie, la liste regroupe d'abord ses types associés, puis les autres, et marque ceux détectés dans le texte (associés à la règle ou non) ;
- **tags** : par catégorie, parmi ceux trouvés, ou n'importe quel autre, ou une saisie (avec l'option « créer un tag ») ;
- **date** : parmi celles trouvées, avec leur libellé, ou une saisie ;
- **règle** : parmi les règles valides, de la plus précise (le plus de conditions) à la moins précise. Pour chacune, on voit le nom et le chemin qu'elle donnerait, et pourquoi elle convient.

**Résultat** : le nom et le chemin finaux, mis à jour à chaque choix.

**Actions :**
- **Valider** : déplace le fichier dans l'archive (en créant les dossiers, avec le suffixe `_2` si besoin), met à jour les statistiques d'utilisation du type, des tags retenus (et de leurs catégories) et de la règle choisie, puis jette l'analyse du document. Si son sous-dossier de l'inbox devient vide, il est supprimé.
- **Supprimer** : supprime le fichier, après confirmation, sans corbeille.
- **Ré-analyser** : refait l'extraction (OCR compris) et efface les choix.
- **Laisser en attente** : passer à autre chose. Le document reste dans l'inbox avec ses choix.
- **Revenir aux propositions** : efface les choix et revient à la détection.
- **Créer une règle** : préremplie avec le type, les tags retenus et le chemin. On voit tout de suite si elle convient au document, avec l'explication de chaque condition, et on peut la tester sur le reste de l'inbox avant de l'enregistrer.

### 6.3 Définitions

Une page par sorte de définition (types, catégories, tags, règles) : lister, créer, modifier, désactiver, réactiver, supprimer.

- La liste affiche la date de création, la date de dernière utilisation et le nombre d'utilisations. On peut trier par dernière utilisation, et les définitions jamais utilisées sont signalées.
- Une **règle désactivée** n'est plus proposée, mais on peut encore la tester.
- Un **tag désactivé** n'est plus détecté. Les règles qui demandent sa catégorie fonctionnent avec les autres tags.
- **Supprimer un type ou une catégorie qu'une règle cite** affiche les règles concernées et propose de le désactiver à la place. Un tag n'est jamais cité par une règle (seule sa catégorie peut l'être) : il se supprime directement.
- Supprimer une définition supprime aussi ses statistiques.
- Pour une règle ou un tag, on peut voir les documents de l'inbox qui lui correspondent.

## 7. Dates

Le jour est toujours lu avant le mois.

| Format | Exemples | Résultat |
|---|---|---|
| Jour-mois-année numérique, avec `/`, `.` ou `-`, jour et mois sur 1 ou 2 chiffres | `17/04/2023`, `2.4.2008` | date complète |
| Pareil, avec une année sur 2 chiffres | `31/01/00`, `03.05.22` | `00`–`49` → 20xx, `50`–`99` → 19xx |
| ISO | `2023-04-17` | date complète |
| Jour, mois en lettres (fr, nl, en, abrégé ou non), année | `17 avril 2023`, `1er mars 2003`, `17 mrt 2023` | date complète |
| Ordre anglais | `April 17, 2023` | date complète |
| Mois et année | `03/2003`, `mars 2003`, `maart 2003` | jour 01 |

**Écartés :** les 8 chiffres collés (`20230417`), l'ordre américain mois/jour, les chiffres séparés par des espaces (`03 05 22`).

**Contrôles :** la date doit exister et tomber entre 1950 et deux ans après aujourd'hui.

**Libellé :** le texte qui précède sur la même ligne (« Date », « Échéance », « Liège, le »). Sinon, l'en-tête de colonne juste au-dessus. « du 01/05/2008 au 01/08/2008 » donne deux dates, de libellés « du » et « au ».

**Présélection :** la date dont le libellé correspond au libellé préféré de la règle choisie. Sinon, celle dont le libellé ressemble à une date d'émission. Sinon, la première du document.

## 8. Exemples de règles (fictifs)

> **Électricité Engie**
> type Facture · contient l'un de [« engie »], [« electrabel »] · demande `{habitation}`
> → `habitations/{habitation}/energie/engie/` · nom par défaut
> → `habitations/rue-de-la-paix/energie/engie/2026-10-15_facture_engie.pdf`

> **Eau SWDE**
> type Facture · contient « swde » · demande `{habitation}`
> → `habitations/{habitation}/eau/`

> **Gaz Engie**
> types Facture, Avis d'échéance · contient « engie » · demande `{habitation}`
> → `habitations/{habitation}/energie/gaz/`
>
> Une facture et un avis d'échéance du même fournisseur archivent au même endroit : une seule règle, plutôt qu'une par type.

> **Fiches de paie Acme**
> type Fiche de paie · contient « acme sa » · demande `{personne}` · date préférée « Période du »
> → `personnes/{personne}/travail/acme/fiches-de-paie/{annee}/` · nom `{date}_fiche-de-paie_acme`
> → `personnes/jean/travail/acme/fiches-de-paie/2026/2026-03-01_fiche-de-paie_acme.pdf`

> **RC familiale**
> type Avis d'échéance · contient « 12/345678 »
> → `divers/assurances/rc-familiale-12-345678/` · nom `{date}_avis-echeance_rc-familiale`

> **Recharge de la Kia chez Engie**
> type Facture · contient « borne de recharge » · demande `{vehicule}`
> → `vehicules/{vehicule}/entretien/{annee}/`
> → `vehicules/kia-ev6/entretien/2026/`

Pour une facture de recharge Engie, les règles « Électricité Engie » et « Recharge de la Kia chez Engie » sont toutes deux valides. La review les propose et l'utilisateur choisit.

## 9. Configuration et stockage

Deux sortes de configuration, séparées :
- la **configuration technique** (comment l'application tourne) : des paramètres à valeurs par défaut, modifiables par variable d'environnement ou dans le `docker-compose`, jamais dans l'interface ;
- les **définitions** (comment classer) : des fichiers dans `PAPERWORK_DATA/definitions/`, gérés dans l'interface.

### 9.1 Paramètres techniques

| Paramètre | Défaut | Rôle |
|---|---|---|
| `PAPERWORK_INBOX` | `~/paperwork/inbox` | documents à valider (surveillé, récursif) |
| `PAPERWORK_ARCHIVE` | `~/paperwork/archive` | documents archivés |
| `PAPERWORK_DATA` | `~/.paperwork` | données internes de l'application |
| `PAPERWORK_INBOX_IGNORE` | `.*, ._*, @eaDir, #recycle, Thumbs.db, desktop.ini` | fichiers et dossiers ignorés dans l'inbox |
| `PAPERWORK_OCR_WORKERS` | 1 ou 2 | extractions simultanées |
| adresse d'écoute | `127.0.0.1` | à ouvrir au réseau si besoin (voir 10) |
| délai de stabilité | quelques secondes | attente avant de prendre en compte un fichier déposé |

### 9.2 Contenu de `PAPERWORK_DATA`

- `definitions/` : `types.yaml`, `categories.yaml`, `tags.yaml`, `rules.yaml`, lisibles et modifiables à la main ;
- `usage.json` : les statistiques d'utilisation (voir 3.7), indexées par l'identifiant de chaque définition ;
- `analyses/` : pour chaque document de l'inbox, le résultat de l'extraction (voir 5.2) et les choix de l'utilisateur (voir 5.4). Jetés à la validation ou à la suppression.

Les définitions et les statistiques sont personnelles. Elles ne sont jamais dans le dépôt Git.

### 9.3 Fichiers de définitions

- **YAML, un fichier par sorte.** Jackson (dé)sérialise directement les classes du modèle : les clés reprennent leurs noms de champ anglais (`name`, `active`, `typeIds`...), les textes sont toujours écrits entre guillemets, et un champ obligatoire absent du fichier fait échouer le rechargement avec une erreur explicite plutôt que silencieusement.
- Les commentaires écrits à la main sont perdus quand l'application réécrit un fichier.
- **Écriture atomique** : fichier temporaire, puis renommage.
- **Copie de la version précédente** (`rules.yaml.bak`, etc.) à chaque écriture.
- **Rechargement automatique** après une modification à la main. Si le fichier est invalide, l'erreur est affichée et la dernière version valide est conservée.

Exemple :

```yaml
- id: "r-014"
  name: "Fiches de paie Acme"
  typeIds:
  - "fiche-de-paie"
  contains:
  - - "acme sa"
  path: "personnes/{personne}/travail/acme/fiches-de-paie/{annee}"
  fileName: "{date}_fiche-de-paie_acme"
  preferredDateLabel: "Période du"
  requestedCategories:
  - "personne"
  active: true
```

### 9.4 Formats acceptés

PDF, JPEG, PNG, archivés tels quels. Le HEIC n'est pas supporté. Chaque image est un document indépendant : un recto et un verso donnent deux fichiers (le second avec `_2` si le nom est le même).

## 10. Déploiement et sécurité

Accès **réseau local**, protégé par un mot de passe partagé (Basic Auth) sur le NAS.

- **Machine locale** : l'application écoute sur `127.0.0.1` par défaut. Un paramètre permet de l'ouvrir au réseau. Les dossiers prennent leurs valeurs par défaut.
- **NAS (Docker)** :
  - le conteneur ne publie aucun port. Traefik le sert sur `paperwork.home.<domaine>` avec le certificat Let's Encrypt existant (`*.home` pointe vers l'IP interne du NAS) ;
  - un middleware Traefik `basicAuth` protège l'accès : un identifiant et un mot de passe partagés par le foyer, hash généré avec `htpasswd` ou `openssl passwd -apr1` ;
  - les trois dossiers sont montés comme volumes et fixés dans le `docker-compose` (dans le conteneur, `~` est le dossier personnel du conteneur) ;
  - l'inbox est partagée en écriture et l'archive en lecture seule pour la famille. `PAPERWORK_DATA` n'est pas partagé.

**Stack :** Java 25, Spring Boot 4, Thymeleaf, Shadleaf, htmx 4. Tesseract en outil externe. Tests uniquement avec des données fictives.

## 11. Choix de conception

| Question | Réponse |
|---|---|
| Combien de choses définir avant le premier document ? | Aucune. Sans règle, le document est proposé dans `divers/a-classer/`. Types, tags et règles se créent depuis la review. |
| En lisant une seule règle, peut-on prévoir le nom et le chemin ? | Oui, à la valeur des tags près (une seule indirection : `{personne}` devient le slug du tag retenu). |
| Pour changer un chemin, un seul endroit ? | La règle. Pour changer le dossier d'un sujet : le nom du tag. |
| Plusieurs règles conviennent ? | La review les propose toutes et l'utilisateur choisit. |
| Mécanisme ou règle de plus ? | Tags pour les sujets et quelques émetteurs (ils évitent de répéter adresses, plaques et noms). Tout le reste se fait par des règles. |
| Protection sans comptes ? | `127.0.0.1` en local. Sur le NAS : Traefik derrière un `basicAuth` (identifiant/mot de passe partagés, pas de comptes individuels). |
| Corbeille ? | Non. Suppression après confirmation. |
| Définitions modifiables dans l'interface ? | Oui, entièrement. Les fichiers YAML restent modifiables à la main. |

## 12. Découpage en tranches verticales (proposition)

1. Inbox : parcours récursif, fichiers ignorés, stabilité, liste, prévisualisation, suppression.
2. Extraction : file d'attente, couche texte et OCR, avancement, ré-analyse.
3. Validation avec le repli `divers/a-classer/`, le nom par défaut, la slugification et `_2`.
4. Types : définition, détection, choix dans la review, choix conservés.
5. Règles sans tags : définition, évaluation, choix, création depuis la review avec test.
6. Dates : détection, libellés, choix, saisie.
7. Catégories et tags : définition, détection, choix, saisie, création depuis une saisie.
8. Surlignage dans la prévisualisation et clic sur une date.
9. Filtres de l'inbox et validation groupée.
10. Pages de gestion des définitions (désactivation, suppression avec avertissement, statistiques d'utilisation).
11. Déploiement Docker derrière Traefik.

## 13. Évolutions possibles, écartées pour l'instant

- **Conversion des HEIC** en JPEG à l'extraction (avec `heif-convert`, en appliquant l'orientation), l'original n'étant supprimé qu'après l'archivage du JPEG.
- **Fusion de plusieurs documents** de l'inbox en un PDF (PDFBox), pour les recto-verso et les lettres photographiées page par page.
- **Archivage en PDF cherchable** : couche texte invisible issue de l'OCR, pour retrouver le contenu par la recherche du NAS. Facile pour les images (sortie `pdf` de Tesseract), plus lourd pour les PDF scannés (OCRmyPDF). C'est l'évolution la plus utile, puisque l'application ne cherche pas dans l'archive.
- **Nom du sous-dossier de l'inbox comme indice** pour présélectionner un tag.
- **Conditions « ne contient pas »** et **expressions régulières** dans les règles.
