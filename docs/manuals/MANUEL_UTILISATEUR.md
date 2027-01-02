# Manuel utilisateur de Cella

Ce guide explique comment utiliser Cella au quotidien dans une petite boutique : enregistrer les produits, suivre le stock, faire les ventes et garder un œil sur les paiements. Il est destiné au propriétaire de la boutique et aux caissiers.

Les exemples de prix sont en FCFA. Cella fonctionne sans connexion Internet et les données de la boutique restent enregistrées sur l'ordinateur utilisé.

---

## 1. À quoi sert Cella

Dans une petite boutique, il arrive qu'on note les ventes dans un cahier, qu'on oublie de retirer un article du stock ou qu'on ait du mal à retrouver le montant exact d'une ancienne vente. Cella permet de regrouper ces opérations au même endroit.

Le commerçant peut enregistrer ses produits, suivre les entrées et les sorties du stock, encaisser les clients et consulter l'historique des ventes. Il peut aussi donner un accès limité à un caissier. Par exemple, une boutique qui vend du savon, du riz et des boissons peut utiliser Cella pour savoir ce qui a été vendu et quels produits doivent bientôt être renouvelés.

Cella fonctionne sans Internet. Les informations sont conservées sur l'ordinateur de la boutique et les montants sont affichés en FCFA.

## 2. Installer et ouvrir

1. Lancer le fichier `Cella-<version>-installer.exe`.
2. Si Windows affiche le message « Windows a protégé votre ordinateur », cliquer sur *Informations complémentaires*, puis sur *Exécuter quand même* si le fichier provient bien de la distribution officielle du projet.
3. Une fois l'installation terminée, ouvrir Cella à partir de l'icône sur le bureau.

Il n'est pas nécessaire d'installer Java séparément pour utiliser la version installée de Cella.

Windows peut afficher cet avertissement parce que l'application n'est pas signée avec un certificat de signature reconnu. Cela ne veut pas automatiquement dire que le fichier est dangereux. Il faut tout de même vérifier que l'installateur vient de la bonne source avant de l'exécuter.

## 3. Le premier démarrage : créer le compte propriétaire

![Créer le compte propriétaire](images/premier-demarrage.png)

1. Saisir le nom du propriétaire.
2. Choisir un code PIN de 4 à 8 chiffres. Éviter les codes faciles à deviner, comme 1234 ou 1111.
3. Cliquer sur *Créer mon compte*.
4. Noter le code de secours sur papier et le conserver dans un endroit sûr.

Le code de secours est affiché une seule fois. Il faut donc le garder dès sa création. Il sert à récupérer l'accès si le propriétaire oublie son code PIN.

Si le code PIN et le code de secours sont tous les deux perdus, ne tentez pas de supprimer ou de modifier les fichiers de la boutique vous-même. Contactez l'équipe du projet avant toute manipulation afin d'éviter de perdre les données. La procédure de récupération doit être confirmée avec l'équipe.

## 4. Se connecter

![Se connecter](images/connexion.png)

1. Choisir son nom dans la liste.
2. Saisir son code PIN.
3. Cliquer sur *Ouvrir la boutique*.

Pour passer à un autre utilisateur, cliquer sur *Changer*, en bas à gauche.

Après cinq codes PIN incorrects, Cella impose un temps d'attente d'une minute. Si les erreurs continuent, le délai augmente progressivement.

Les droits ne sont pas les mêmes pour tous les utilisateurs :

| Fonction | Propriétaire | Caissier |
| --- | --- | --- |
| Vendre, consulter l'historique et l'accueil | oui | oui |
| Consulter le stock et recevoir une livraison | oui | oui |
| Voir les prix d'achat | oui | non |
| Ajouter ou modifier un produit | oui | non |
| Corriger le stock | oui | non |
| Annuler une vente | oui | non |
| Gérer les fournisseurs, l'équipe et les sauvegardes | oui | non |

Le propriétaire garde donc les fonctions de gestion. Le caissier peut s'occuper des ventes sans avoir accès aux informations sensibles de la boutique.

## 5. Les produits

![La liste des produits](images/produits.png)

Pour ajouter un produit, ouvrir *Produits*, puis cliquer sur *Ajouter un produit*. Il faut renseigner au minimum son nom, son prix de vente et son unité.

Choisissez bien l'unité au départ : elle ne peut plus être changée ensuite. Par exemple :
- **Pièce** : un savon ou une bouteille vendue à l'unité.
- **Sac** : un sac de riz ou de farine.
- **Kilogramme (kg)** : un produit vendu au poids, comme le sucre.
- **Litre (L)** : un liquide vendu au litre, comme l'huile.

Pour modifier un produit, le sélectionner dans la liste, ouvrir *Voir le produit*, puis effectuer les changements nécessaires.

![Modifier un produit](images/modifier-produit.png)

Si la boutique possède déjà beaucoup d'articles, il est possible de les ajouter à partir d'un fichier CSV. Cliquer sur *Importer des produits*, choisir le fichier, vérifier les informations affichées, puis sélectionner *Ajouter les produits choisis*. Si un produit semble déjà exister, Cella le signale comme « Doublon à vérifier ». Il vaut mieux vérifier la liste avant de confirmer l'importation.

![Importer un fichier](images/import.png)

## 6. Le stock

![La page Stock](images/stock.png)

La page *Stock* permet de suivre les quantités disponibles et de garder une trace des mouvements.

| Besoin | Marche à suivre |
| --- | --- |
| Enregistrer une livraison simple | Cliquer sur *Nouvelle livraison*, choisir le produit, indiquer la quantité et ajouter une note si nécessaire, puis cliquer sur *Ajouter au stock*. |
| Corriger une erreur ou signaler une perte | Cliquer sur *Corriger le stock*, choisir d'ajouter ou de retirer une quantité et préciser le motif. |
| Être averti quand un produit devient presque indisponible | Définir un *Seuil de stock bas* pour le produit. |

Le motif demandé lors d'une correction permet de comprendre pourquoi la quantité a changé. Par exemple, on peut indiquer une erreur de comptage, un produit abîmé ou une perte. Il ne faut pas effacer un ancien mouvement : l'historique permet de retrouver l'origine d'une différence de stock et de comprendre ce qui s'est passé.

## 7. Vendre

![Remplir le panier](images/vente.png)

1. Ouvrir *Ventes*.
2. Choisir un produit et cliquer sur *Ajouter au panier*.
3. Ajuster la quantité. Si un prix différent a été convenu avec le client, le modifier dans le panier.
4. Vérifier le panier, puis cliquer sur *Encaisser*.
5. Choisir le moyen de paiement.

![Choisir le paiement](images/paiement.png)

Les moyens de paiement disponibles sont les suivants :

| Paiement | Ce qu'il faut faire |
| --- | --- |
| Espèces | Confirmer avec *Oui, espèces reçues*. |
| Mobile Money | Saisir ou copier la référence indiquée dans le SMS de paiement. Cella ne vérifie pas directement la transaction auprès de MTN ou d'Orange : il faut donc vérifier le paiement avant de le valider. |
| Crédit | Choisir un client existant ou en ajouter un nouveau. |

![Vendre à crédit](images/credit.png)

Cella empêche de vendre une quantité supérieure au stock disponible.

![La vente est enregistrée](images/vente-enregistree.png)

Si le courant se coupe pendant une vente, il faut d'abord relancer Cella et vérifier l'historique des ventes ainsi que la quantité en stock. Cela permet de savoir si la vente a été enregistrée avant de recommencer l'opération. En cas de doute, ne pas encaisser une deuxième fois sans avoir vérifié.

## 8. Retrouver ou annuler une vente

![L'historique](images/historique.png)

Pour retrouver une ancienne vente, ouvrir *Ventes*, puis *Historique des ventes*. La recherche peut se faire à partir d'un reçu, d'une date ou du statut de la vente.

Cliquer sur *Ouvrir le reçu* pour revoir les articles et les prix enregistrés au moment de l'achat.

Pour donner un reçu au client, cliquer sur *Imprimer le reçu*, puis choisir l'imprimante. Sans imprimante, choisir *Microsoft Print to PDF* pour enregistrer le reçu dans un fichier. Si l'impression échoue, la vente reste enregistrée : il suffit de réessayer.

Seul le propriétaire peut annuler une vente. Il doit choisir la vente concernée et indiquer un motif. Les produits sont ensuite remis dans le stock.

![Annuler une vente](images/annuler.png)

Une vente annulée reste visible dans l'historique pour garder une trace de l'opération. C'est important pour pouvoir expliquer une différence de caisse ou de stock. L'annulation ne doit pas faire disparaître l'historique de ce qui s'est passé.

## 9. Les clients et leurs dettes

![Les clients](images/clients.png)

La page *Clients* permet de retrouver les personnes qui ont acheté à crédit. Elle affiche le montant total dû ainsi que la dette associée à chaque client.

Cliquer sur *Ouvrir le client* pour consulter ses ventes à crédit.

![Un client](images/client.png)

Pour enregistrer un remboursement :

1. Ouvrir le client, puis saisir le montant reçu.
2. Choisir *Espèces* ou *Mobile Money*. Pour Mobile Money, saisir aussi la référence du SMS.
3. Cliquer sur *Vérifier*. Cella montre la dette actuelle et le solde restant.
4. Cliquer sur *Confirmer le remboursement*.

![Enregistrer un remboursement](images/remboursement.png)

Cella refuse un montant plus grand que la dette. Si l'enregistrement est interrompu, utiliser *Réessayer le remboursement enregistré* : il ne sera pas compté deux fois.

## 10. Les fournisseurs et les achats

Cette partie est réservée au propriétaire.

1. Ouvrir *Fournisseurs*, puis cliquer sur *Ajouter un fournisseur*.
2. Renseigner son nom et son numéro de téléphone.
3. Ouvrir la fiche du fournisseur et choisir *Nouvel achat*.
4. Ajouter les produits achetés, leur quantité et leur prix d'achat.
5. Vérifier les lignes, puis cliquer sur *Enregistrer l'achat*.

![Un achat](images/achat.png)

![Les achats chez un fournisseur](images/fournisseur.png)

Une fois enregistré, l'achat fait entrer les quantités correspondantes dans le stock. Un achat déjà enregistré ne peut pas être modifié. Si une quantité est incorrecte, passer par la page *Stock* pour faire une correction en indiquant le motif.

Il faut utiliser *Nouvel achat* lorsqu'on veut garder les détails d'une commande passée auprès d'un fournisseur, notamment les produits et leurs prix d'achat. *Nouvelle livraison* sert plutôt à ajouter une quantité au stock sans enregistrer un achat fournisseur détaillé, par exemple lorsqu'on corrige une entrée ou qu'on reçoit des articles dont l'achat a déjà été suivi ailleurs.

## 11. L'accueil

![L'accueil](images/accueil.png)

L'accueil donne un aperçu rapide de l'activité de la boutique.

- **Ventes encaissées** : l'argent reçu pendant la période affichée : espèces, Mobile Money et remboursements des clients.
- **Ventes à crédit** : le total vendu à crédit pendant la période. Pour savoir ce que les clients doivent encore, ouvrir la page *Clients*.
- **Panier moyen encaissé** : le montant moyen d'une vente payée en espèces ou par Mobile Money.
- **Stock à surveiller** : les produits dont la quantité approche du seuil défini.
- **À réapprovisionner** : les articles qu'il serait utile de commander ou de recevoir bientôt.

Ces chiffres servent à prendre rapidement la température de la boutique. Pour les détails d'une opération, il faut ouvrir la page correspondante.

## 12. L'équipe

![L'équipe](images/equipe.png)

Dans la page *Équipe*, le propriétaire peut ajouter un caissier, modifier son code PIN ou désactiver son accès.

Un utilisateur désactivé ne peut plus se connecter, mais son compte n'est pas effacé. Ses anciennes ventes gardent son nom. Cela permet de savoir qui a effectué chaque opération, même si cette personne ne travaille plus dans la boutique.

## 13. Sauvegarder et restaurer

![Les paramètres](images/parametres.png)

Pour sauvegarder les données de la boutique :

1. Ouvrir *Paramètres*.
2. Cliquer sur *Choisir un dossier*. Il est préférable de choisir une clé USB ou un autre support externe.
3. Cliquer sur *Créer une sauvegarde*.
4. Vérifier que la sauvegarde a bien été créée.

Cella rappelle de faire une sauvegarde après sept jours. Il vaut mieux en faire régulièrement, surtout après une journée avec beaucoup de ventes ou de changements de stock.

Pour restaurer une ancienne sauvegarde, cliquer sur *Choisir une sauvegarde* et sélectionner le fichier voulu. Attention : les opérations réalisées après la date de cette sauvegarde seront remplacées. Il faut donc vérifier la date du fichier avant de confirmer.

Garder la seule sauvegarde sur le même ordinateur n'est pas une bonne idée. Si l'ordinateur tombe en panne, est volé ou si son disque est endommagé, la sauvegarde risque d'être perdue avec les données originales. Une clé USB ou un autre support séparé permet de conserver une copie ailleurs.

## 14. En cas de problème

| Ce que je vois | Ce que je peux faire |
| --- | --- |
| « Impossible de démarrer Cella » | Lire le message affiché, ne supprimer aucun fichier de la boutique et essayer *Réessayer*. Si le problème continue, noter le message exact pour le transmettre à l'équipe. |
| Code PIN oublié par un caissier | Demander au propriétaire de modifier le code dans la page *Équipe*. |
| Code PIN du propriétaire oublié | Utiliser l'option *Code PIN du propriétaire oublié ?* et suivre les étapes avec le code de secours. |
| Produit introuvable | Vérifier si le produit a été archivé. |
| Une vente semble manquer après une coupure | Consulter l'historique et vérifier le stock avant de refaire la vente. |

Pendant les essais sur Windows, il faut noter les problèmes réellement rencontrés, avec le message affiché et l'étape à laquelle ils se produisent. Il ne faut pas inscrire un test comme réussi s'il n'a pas été effectué. Ces remarques aideront l'équipe à corriger les derniers problèmes avant la présentation.

## 15. Ce que Cella ne fait pas encore

Dans cette version, certaines fonctions ne sont pas encore disponibles :

- Écrire le nom de la boutique sur le reçu imprimé.
- Transférer du stock entre deux boutiques.
- Consulter et gérer la boutique depuis un téléphone.

Cette liste doit être vérifiée une dernière fois avant la présentation, car elle peut évoluer avec les prochaines mises à jour.
