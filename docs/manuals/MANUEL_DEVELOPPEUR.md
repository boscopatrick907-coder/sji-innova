# Manuel développeur de Cella

**À écrire par Charles.** Le plan, les étapes et les images ont été préparés avec une aide IA. Les lignes « ✍ » sont à rédiger.

**Comment le terminer** (une soirée)

1. Suivez les commandes sur votre PC et corrigez ce qui est différent.
2. Remplacez chaque ligne « ✍ » par vos phrases. Ouvrez le fichier indiqué avant d'écrire.
3. Envoyez-le depuis **votre** compte GitHub. À la fin, il ne reste aucune ligne « ✍ ».

---

## 1. Le projet en bref

| | |
| --- | --- |
| Langage | Java 21 |
| Construction | Maven, avec le script `mvnw` du projet |
| Interface | Swing, avec FlatLaf |
| Base de données | SQLite, un fichier `cella.db` par boutique |
| Tests | JUnit 5 |
| Vérification | GitHub Actions, sur Windows et Linux, à chaque envoi |

✍ Pourquoi une application de bureau et SQLite, plutôt qu'un site et un serveur.

## 2. Installer et construire

Il faut Git et un **JDK 21**. `java -version` et `javac -version` doivent afficher 21.

```powershell
git clone https://github.com/boscopatrick907-coder/sji-innova.git
cd sji-innova
.\mvnw.cmd clean verify
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ./data/test-shop
```

Sous Linux ou macOS : `./mvnw`. `--data-dir` ouvre une boutique d'essai : ne jamais tester sur une vraie boutique.

✍ Les problèmes que vous avez eus la première fois, et leur solution.

## 3. L'organisation du code

| Module ou dossier | Rôle |
| --- | --- |
| `core` | Les règles et la base de données. Il ne connaît pas l'écran |
| `core/.../product`, `stock`, `sale`, `customer`, `supplier`, `staff` | Une règle métier par dossier |
| `core/.../persistence` | Le seul endroit avec du SQL |
| `desktop` | Les écrans. Il utilise `core` |
| `desktop/.../shell` | Démarrage, menu, langue, dossier des données |
| `desktop/src/main/resources/.../i18n` | Les textes en français et en anglais |
| `release` | L'installateur Windows |

Un écran appelle un **service**, le service appelle un **dépôt** (*repository*), le dépôt écrit dans SQLite :

```text
SuppliersPanel → SupplierService → SupplierRepository (interface) → SqliteSupplierRepository → cella.db
```

✍ Pourquoi séparer `core` et `desktop`. Schémas : [architecture](../diagrams/01-architecture.md),
[classes](../diagrams/03-domain-classes.md).

## 4. Les règles à respecter

1. L'argent est un nombre entier de FCFA (`long`). Une quantité est en millièmes : `1500` = 1,5 kg. Jamais `double`.
2. Une vente, un achat ou un mouvement s'ajoute. Il ne se modifie pas et ne s'efface pas : des *triggers* l'interdisent.
3. Une action complète est dans **une transaction** : tout est enregistré, ou rien.
4. Chaque action a un identifiant. Réessayer avec le même ne l'enregistre pas deux fois.
5. La base ne travaille jamais sur le fil de Swing : utiliser `SwingWorker`.
6. Un droit se vérifie dans `StaffPermissions`, pas seulement en cachant un bouton.

✍ Expliquer les règles 3 et 4 avec **votre** code : l'annulation d'une vente (`SqliteSaleRepository`, `SaleCancellation`).

## 5. La base de données

Le numéro de version est dans `SqliteDatabase.SCHEMA_VERSION` (13 avec les fournisseurs). Au démarrage, une ancienne
boutique passe par chaque migration, dans une transaction. Une boutique plus récente que l'application est refusée.

| Version | Ajout |
| --- | --- |
| 1 à 3 | Produits, stock, mouvements |
| 4 à 5 | Ventes, annulations |
| 6 à 9 | Familles, photos, import, référence sur chaque ligne vendue |
| 10 | Archivage des produits |
| 11 | Équipe et codes PIN |
| 12 | Clients, crédit, Mobile Money |
| 13 | Fournisseurs et achats |

✍ Vérifier ce tableau dans `SqliteDatabase.initialize()`, puis expliquer une migration ligne par ligne.

## 6. Exemple : ajouter une page

La page *Fournisseurs* est un exemple récent et complet. Dans l'ordre :

1. Les tables : `SupplierMigration`, puis `SCHEMA_VERSION`.
2. Les règles : le dossier `core/.../supplier`.
3. Le SQL : `SqliteSupplierRepository`.
4. Les droits : `StaffPermissions.suppliers`.
5. L'écran : `SuppliersPanel` et `PurchaseForm`, avec `CatalogStyle` ([guide de style](../desktop/STYLE_GUIDE.md)).
6. Le menu : `ShellPanel`.
7. Les textes : `messages_fr.properties` **et** `messages_en.properties`.
8. Les tests : `SupplierPurchaseTest` et `SuppliersPanelTest`.

✍ Suivre ces étapes dans le code et dire ce que fait chacune, en une phrase.

## 7. Les tests

```powershell
.\mvnw.cmd clean verify                                             # tout
.\mvnw.cmd -pl core test "-Dtest=SupplierPurchaseTest"              # un seul test
```

✍ Choisir un test que vous avez écrit : ce qu'il vérifie, et ce qui se passe si on casse le code.

## 8. Travailler à plusieurs

Une branche par tâche, une *pull request*, les deux vérifications vertes, puis la fusion. Personne n'écrit directement sur
`main` et personne ne réécrit l'historique. Voir [le plan de l'équipe](../team/README.md).

## 9. Livrer une version

*Actions → Windows installer → Run workflow*, puis télécharger **Cella-Windows**. Voir
[l'installateur](../desktop/INSTALLER.md).

## 10. Dépannage

| Où | Quoi |
| --- | --- |
| `%APPDATA%\Cella` | Les données de la boutique. Ne pas les effacer |
| `%APPDATA%\Cella\logs\cella-0.log` | Le journal, avec les erreurs détaillées |
| [DATA_FOLDER.md](../desktop/DATA_FOLDER.md) | Deux Cella ouverts en même temps, dossier verrouillé |

✍ Raconter le problème d'ouverture sur votre PC : ce que vous avez vu, la cause, la solution.

## 11. Limites connues

Pas de reçu imprimé, pas de transfert entre boutiques, pas de synchronisation en ligne. Un code PIN ne chiffre pas le
fichier de la boutique. ✍ Vérifier cette liste la veille de la défense.
