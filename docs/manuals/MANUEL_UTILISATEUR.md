# Manuel utilisateur de Cella

**À écrire par Jean Pascal.** Le plan, les étapes et les images ont été préparés avec une aide IA. Les lignes « ✍ » sont à rédiger.

**Comment le terminer** (une soirée)

1. Ouvrez la [boutique de démonstration](../defense/DEMO_SHOP.md) et faites chaque étape vous-même.
2. Remplacez chaque ligne « ✍ » par deux ou trois phrases à vous, comme si vous parliez à un commerçant.
3. Si une étape ne marche pas comme écrit ici, corrigez-la et dites-le au groupe.
4. Envoyez-le depuis **votre** compte GitHub. À la fin, il ne reste aucune ligne « ✍ ».

---

## 1. À quoi sert Cella

✍ Le problème d'une petite boutique, puis ce que Cella change. Un exemple vrai d'une boutique que vous connaissez.

À dire : Cella marche sans internet ; les données restent sur l'ordinateur de la boutique ; les prix sont en FCFA.

## 2. Installer et ouvrir

1. Lancer `Cella-<version>-installer.exe`.
2. Si Windows affiche « Windows a protégé votre ordinateur » : *Informations complémentaires*, puis *Exécuter quand même*.
3. Ouvrir Cella avec l'icône du bureau. Il ne faut pas installer Java.

✍ Pourquoi Windows affiche cet avertissement (l'application n'est pas signée).

## 3. Le premier démarrage : le propriétaire

![Créer le compte propriétaire](images/premier-demarrage.png)

1. Saisir son nom et un code PIN de 4 à 8 chiffres. Les suites faciles comme 1234 ou 1111 sont refusées.
2. Cliquer sur *Créer mon compte*.
3. **Noter le code de secours sur papier.** Il n'est affiché qu'une fois.

✍ Que se passe-t-il si on perd le code PIN **et** le code de secours ?

## 4. Se connecter

![Se connecter](images/connexion.png)

1. Choisir son nom, saisir son code PIN, puis *Ouvrir la boutique*.
2. Pour changer de personne : le bouton *Changer*, en bas à gauche.

Après 5 codes faux, il faut attendre 1 minute, puis de plus en plus longtemps.

| | Propriétaire | Caissier |
| --- | --- | --- |
| Vendre, voir l'historique et l'accueil | oui | oui |
| Voir le stock, recevoir une livraison | oui | oui |
| Voir les prix d'achat | oui | non |
| Ajouter ou modifier un produit | oui | non |
| Corriger le stock | oui | non |
| Annuler une vente | oui | non |
| Fournisseurs, équipe, sauvegardes | oui | non |

## 5. Les produits

![La liste des produits](images/produits.png)

**Ajouter :** *Produits*, puis *Ajouter un produit*. Le nom, le prix de vente et l'unité sont obligatoires.
L'unité ne peut plus changer ensuite.

**Modifier :** choisir le produit, *Voir le produit*, puis modifier.

![Modifier un produit](images/modifier-produit.png)

**Ajouter beaucoup de produits :** *Importer des produits*, choisir un fichier CSV, vérifier la liste, puis
*Ajouter les produits choisis*. Un produit déjà présent est signalé « Doublon à vérifier ».

![Importer un fichier](images/import.png)

✍ La différence entre pièce, sac, kilogramme et litre, avec un exemple de chaque.

## 6. Le stock

![La page Stock](images/stock.png)

| Je veux | Je fais |
| --- | --- |
| Ajouter une livraison simple | *Nouvelle livraison* : produit, quantité, note, puis *Ajouter au stock* |
| Corriger une erreur ou une perte | *Corriger le stock* : ajouter ou retirer, avec un motif |
| Être prévenu avant la rupture | *Seuil de stock bas* : la quantité minimale |

✍ Pourquoi Cella demande un motif, et pourquoi on n'efface jamais un mouvement.

## 7. Vendre

![Remplir le panier](images/vente.png)

1. *Ventes* : choisir un produit, puis *Ajouter au panier*.
2. Changer la quantité ou le prix dans le panier si le client a négocié.
3. Cliquer sur *Encaisser*, puis choisir comment le client paie.

![Choisir le paiement](images/paiement.png)

| Paiement | Ce qu'il faut |
| --- | --- |
| Espèces | Confirmer avec *Oui, espèces reçues* |
| Mobile Money | Copier la référence du SMS. Cella ne contacte pas MTN ou Orange |
| Crédit | Choisir ou ajouter le client |

![Vendre à crédit](images/credit.png)

Cella refuse de vendre plus que le stock.

![La vente est enregistrée](images/vente-enregistree.png)

✍ Que se passe-t-il si le courant se coupe pendant une vente ? Essayez, puis décrivez ce que vous avez vu.

## 8. Retrouver ou annuler une vente

![L'historique](images/historique.png)

1. *Ventes*, puis *Historique des ventes*. On peut chercher un reçu, une date ou un statut.
2. *Ouvrir le reçu* montre les articles et les prix de ce jour-là.
3. Le propriétaire peut annuler, avec un motif. Les produits reviennent dans le stock.

![Annuler une vente](images/annuler.png)

✍ Pourquoi une vente annulée reste visible dans l'historique.

## 9. Les clients et leurs dettes

![Les clients](images/clients.png)

La page montre le total dû et la dette de chaque client. *Ouvrir le client* montre ses ventes à crédit.

![Un client](images/client.png)

✍ À compléter quand la page des remboursements (W3, Willy) sera prête. Sinon, dire que ce n'est pas encore possible.

## 10. Les fournisseurs et les achats

Pour le propriétaire seulement.

1. *Fournisseurs*, puis *Ajouter un fournisseur* : nom et téléphone.
2. Ouvrir le fournisseur, puis *Nouvel achat*.
3. Pour chaque produit : quantité, prix d'achat, puis *Ajouter*.
4. *Enregistrer l'achat*. Les produits entrent dans le stock tout de suite.

![Un achat](images/achat.png)

![Les achats chez un fournisseur](images/fournisseur.png)

Un achat enregistré ne se modifie pas. En cas d'erreur de quantité, corriger le stock dans la page *Stock*.

✍ Quand utiliser *Nouvel achat*, et quand utiliser *Nouvelle livraison* dans la page Stock ?

## 11. L'accueil

![L'accueil](images/accueil.png)

✍ Expliquer chaque chiffre avec vos mots : ventes, panier moyen, stock à surveiller, produits à réapprovisionner.

## 12. L'équipe

![L'équipe](images/equipe.png)

Ajouter un caissier, changer un code PIN, désactiver un accès. Une personne n'est jamais effacée : ses ventes portent
son nom.

## 13. Sauvegarder et restaurer

![Les paramètres](images/parametres.png)

1. *Paramètres*, *Choisir un dossier*, de préférence sur une clé USB.
2. *Créer une sauvegarde*. Cella rappelle de le faire après sept jours.
3. Pour revenir en arrière : *Choisir une sauvegarde*. **Tout ce qui a été fait après cette sauvegarde est remplacé.**

✍ Pourquoi il ne faut pas garder la sauvegarde seulement sur le même ordinateur.

## 14. En cas de problème

| Ce que je vois | Ce que je fais |
| --- | --- |
| « Impossible de démarrer Cella » | Lire le message, ne rien effacer, puis *Réessayer* |
| Code PIN oublié (caissier) | Le propriétaire le change dans *Équipe* |
| Code PIN oublié (propriétaire) | *Code PIN du propriétaire oublié ?*, avec le code de secours |
| Produit introuvable | Vérifier s'il a été archivé |

✍ Ajouter les problèmes rencontrés pendant le [test sur Windows](../defense/windows-test.md).

## 15. Ce que Cella ne fait pas encore

Imprimer un reçu, transférer du stock entre deux boutiques, montrer la boutique sur un téléphone.
✍ Vérifier cette liste la veille de la défense.
