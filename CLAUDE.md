# Paperwork

Application qui classe, renomme et range la paperasse d'un foyer : inbox → review → archive.

## Documents de référence
- `docs/analyse-fonctionnelle.md` : le besoin et les règles métier. Avant de travailler sur
  une tranche, lis les sections concernées (les sections sont numérotées, ex. §5.3).
  C'est la référence : si le code doit s'en écarter, propose d'abord la modification du document.
- `docs/architecture.md` : structure du code et décisions techniques.
- `docs/backlog.md` : tranches verticales et leur statut.
- `docs/pdfjs-viewer.md` : viewer PDF vendoré (pdf.js complet) et procédure de mise à jour de version.

## Stack
Java 25, Spring Boot 4, Thymeleaf, Shadleaf, htmx 4. Tesseract en outil externe.
Pas de base de données : définitions en YAML, analyses en fichiers (voir analyse §9).

### Shadleaf

Index de la documentation pour agents : https://shadleaf.dev/current/llms.txt (remplace current par le dossier de la version utilisée dans gradle/libs.versions.toml).
Lis la page Markdown d’un composant (.../components/<nom>.md) avant de l’utiliser, et n’utilise que les attributs de son tableau.
Shadleaf, ce sont des balises Thymeleaf sl: rendues côté serveur, pas du React : pas de JSX, ni Radix, ni asChild.

### htmx

htmx 4 uniquement. L’héritage est explicite (:inherited) ; ne recopie jamais d’exemples htmx 2.

## Commandes
- Build : `./gradlew build`
- Tests : `./gradlew test`
- Lancer : `./gradlew bootRun`

## Règles
- Avancer par tranches verticales, du domaine jusqu'à l'écran. Une tranche à la fois.
- Commencer chaque tranche en mode plan : critères d'acceptation, puis étapes. Attendre validation.
- Tests uniquement avec des données fictives. Jamais de vrais documents, noms, adresses,
  plaques ou numéros de contrat dans le dépôt.
- Les définitions personnelles (`~/.paperwork`) ne sont jamais dans le dépôt.
- Ne jamais perdre ni écraser un fichier (suffixe `_2`). Rien ne bouge sans validation.
- Garder simple : pas de mécanisme sans cas réel (voir analyse §13 pour ce qui est écarté).

## Langue
Documentation et interface en français. Code (noms de classes, méthodes) en anglais.