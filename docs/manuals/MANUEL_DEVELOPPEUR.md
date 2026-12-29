# Manuel développeur de Cella

**Auteur : Charles (TAKOU DEFOHANG Charles Roger).** Préparé avec une aide IA.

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

**Pourquoi une application de bureau et SQLite ?** Une boutique doit vendre même sans internet. Un site s'arrête quand le
réseau tombe, et un serveur demande quelqu'un pour l'installer et le surveiller. Cella travaille directement sur
l'ordinateur de la boutique. SQLite garde toute la boutique dans un seul fichier, et une vente y est enregistrée en
entier ou pas du tout, même si le courant se coupe.

## 2. Installer et construire

Il faut Git et un **JDK 21**. `java -version` et `javac -version` doivent afficher 21.

```powershell
git clone https://github.com/boscopatrick907-coder/sji-innova.git
cd sji-innova
.\mvnw.cmd clean verify
java -jar desktop/target/innova-desktop-0.1.0-SNAPSHOT.jar --data-dir ./data/test-shop
```

Sous Linux ou macOS : `./mvnw`. `--data-dir` ouvre une boutique d'essai : ne jamais tester sur une vraie boutique.

**Les problèmes que j'ai eus, et leur solution**

| Ce que j'ai vu | La cause | La solution |
| --- | --- | --- |
| Mon PC avait seulement le JDK 23 | Le projet demande le JDK 21 | Installer Temurin JDK 21, mettre `JAVA_HOME` sur son dossier, puis ouvrir un nouveau terminal |
| `Unable to access jarfile` | Le terminal n'était pas dans le dossier du projet | `cd sji-innova`, puis relancer la commande |
| PowerShell coupe une option comme `-Dtest=...` | Il ne la lit pas comme un seul mot | Mettre l'option entre guillemets : `"-Dtest=BasketTest"` |
| `git push` s'arrête avec `HTTP2 framing layer` | Ma connexion est lente | `git -c http.version=HTTP/1.1 push` |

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

**Pourquoi séparer `core` et `desktop` ?** `core` contient les règles, `desktop` contient les écrans, et `core` ne connaît
pas Swing. On peut donc tester une règle sans ouvrir de fenêtre, et changer un écran sans toucher aux règles. Exemple :
« on ne vend pas plus que le stock » est vérifié dans `core`. Même si un écran oublie de le vérifier, la vente est
refusée. Plus tard, une autre interface pourrait utiliser le même `core`.

Schémas : [architecture](../diagrams/01-architecture.md),
[classes](../diagrams/03-domain-classes.md).

## 4. Les règles à respecter

1. L'argent est un nombre entier de FCFA (`long`). Une quantité est en millièmes : `1500` = 1,5 kg. Jamais `double`.
2. Une vente, un achat ou un mouvement s'ajoute. Il ne se modifie pas et ne s'efface pas : des *triggers* l'interdisent.
3. Une action complète est dans **une transaction** : tout est enregistré, ou rien.
4. Chaque action a un identifiant. Réessayer avec le même ne l'enregistre pas deux fois.
5. La base ne travaille jamais sur le fil de Swing : utiliser `SwingWorker`.
6. Un droit se vérifie dans `StaffPermissions`, pas seulement en cachant un bouton.

**Exemple : annuler une vente**

- **Une transaction (règle 3).** `SqliteSaleRepository.voidSale` commence par `BEGIN IMMEDIATE`. Elle ajoute un événement
  « annulée » avec le motif et la personne, remet chaque produit en stock, écrit une ligne dans `audit_log`, puis fait
  `COMMIT`. Si une étape échoue, `ROLLBACK` retire tout. Une vente n'est donc jamais annulée sans le retour du stock.
- **Un identifiant (règle 4).** La page choisit l'identifiant quand le propriétaire ouvre la question.
  `SaleCancellation.send` écrit d'abord la demande dans un petit fichier, l'envoie, puis efface le fichier quand la
  réponse est certaine. Après une coupure, Cella retrouve la demande, mais ne l'envoie jamais seule : le propriétaire
  clique. La demande garde le même identifiant. `voidSale` le cherche d'abord : s'il existe déjà, elle rend le résultat
  enregistré, et le stock ne revient pas deux fois.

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

**Exemple : ma migration 9, `SaleLineReferenceMigration`.** Elle ajoute la référence du produit (`P-0001`) sur chaque
ligne vendue. SQLite ne permet pas d'ajouter une colonne obligatoire sans valeur par défaut : il faut donc
refaire la table.

1. Garder la définition des index et des triggers de `sale_items`.
2. Créer `sale_items_v9`, avec la colonne `product_reference` obligatoire (`NOT NULL`).
3. Copier chaque ligne dans le même ordre, avec la référence de son produit. Si un produit manque, la copie échoue.
4. Supprimer l'ancienne table et donner son nom à la nouvelle.
5. Recréer les index et les triggers.

Ensuite, `initialize()` écrit `user_version = 9`. À la fin, elle vérifie les clés étrangères et fait `COMMIT`. En cas
d'erreur, `ROLLBACK` laisse l'ancienne boutique comme elle était.

## 6. Exemple : ajouter une page

La page *Fournisseurs* est un exemple récent et complet. Dans l'ordre :

1. **Les tables.** `SupplierMigration` crée `suppliers`, `purchases` et `purchase_items`. `SCHEMA_VERSION` passe à 13.
2. **Les règles.** Le dossier `core/.../supplier` : `PurchaseLine` refuse une quantité nulle ou un prix négatif, et
   `SupplierRepository` est l'interface que le service appelle.
3. **Le SQL.** `SqliteSupplierRepository` enregistre l'achat et ajoute les produits au stock dans une seule transaction.
4. **Les droits.** `StaffPermissions.suppliers` refuse tout à un caissier, car la page montre les prix d'achat.
   `AppContext.suppliers()` relie le service, le dépôt et ces droits.
5. **L'écran.** `SuppliersPanel` montre les fournisseurs et `PurchaseForm` saisit un achat. Ils utilisent `CatalogStyle`
   ([guide de style](../desktop/STYLE_GUIDE.md)), et `Background` travaille hors du fil de Swing.
6. **Le menu.** `ShellPanel` ajoute l'entrée seulement si `canManage()` est vrai, donc pour le propriétaire.
7. **Les textes.** Chaque texte a la même clé dans `messages_fr.properties` **et** `messages_en.properties`.
8. **Les tests.** `SupplierPurchaseTest` vérifie la base : un nouvel essai, un achat refusé en entier, les droits.
   `SuppliersPanelTest` clique sur la vraie page.

## 7. Les tests

```powershell
.\mvnw.cmd clean verify                                             # tout
.\mvnw.cmd -pl core test "-Dtest=SupplierPurchaseTest"              # un seul test
```

**Exemple : un test que j'ai écrit.** `BasketTest.eachLineRoundsHalvesUpToWholeFcfa` vérifie l'arrondi en FCFA entiers :
1,5 kg à 333 FCFA font 499,5, donc 500 FCFA. Si on remplace `HALF_UP` par `DOWN` dans `BasketLine.total()`, le test échoue :
il attend 500 et reçoit 499. Le prix montré à la caisse serait alors différent du prix enregistré par `SaleService`.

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

**Le problème d'ouverture sur mon PC.** J'ai installé Cella 0.9.3 et j'ai cru que l'application ne s'ouvrait pas. La cause :
l'installateur se ferme sans message et n'ouvre pas Cella. J'avais ouvert l'installateur une deuxième fois, pas
l'application. La solution : ouvrir **Cella** avec l'icône du bureau et attendre un peu la première fois. Pour savoir si
Cella a vraiment démarré, regarder le journal : chaque démarrage y ajoute une ligne `Starting Cella`.

## 11. Limites connues

Pas de reçu imprimé, pas de transfert entre boutiques, pas de synchronisation en ligne. Un code PIN ne chiffre pas le
fichier de la boutique. Liste vérifiée dans le code le 29 décembre 2026, à revoir la veille de la
défense.
