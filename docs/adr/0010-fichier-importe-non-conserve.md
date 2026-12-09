# 0010 – Le fichier de relevé importé n'est pas conservé

- **Date :** 2026-12-09
- **Statut :** Proposé

## Contexte

Un relevé bancaire contient des données personnelles : numéro de compte, solde, et pour chaque opération des commerçants, des lieux et des noms de tiers (virements reçus ou émis). L'import n'a besoin du fichier que le temps de le lire ([conception de l'import](../explanation/import-releves-bancaires.md)).

Le garder permettrait de rejouer un import ou d'étudier un fichier mal lu, mais obligerait à le stocker, à le protéger, à fixer une durée de conservation et à le supprimer avec le compte de l'utilisateur, alors que les opérations créées gardent déjà l'essentiel. Le RGPD demande de ne conserver que les données nécessaires (minimisation).

## Décision

Le fichier envoyé à l'import est lu en mémoire par le back puis abandonné : il n'est **ni écrit sur disque, ni stocké en base, ni journalisé**. Le résultat de l'analyse n'est pas non plus gardé par le back : le front le conserve le temps de la vérification et renvoie les lignes retenues au moment de valider.

Seuls restent, sur chaque opération créée, l'identifiant bancaire (`FITID`) et le libellé bancaire, et sur le compte, s'il le demande, son numéro bancaire.

## Conséquences

- Pas de stockage de fichiers, de durée de conservation ni de purge à gérer pour l'import.
- La validation ne peut pas relire le fichier : le back revérifie les lignes reçues (compte de l'utilisateur, doublons, type de catégorie) sans faire confiance au front.
- Un fichier mal lu ne peut pas être retrouvé sur le serveur : le message d'erreur invite l'utilisateur à le signaler, et le cas est reproduit dans un fichier de test aux données inventées.
- Les journaux du serveur ne doivent contenir ni contenu de fichier ni libellé bancaire, y compris dans les messages d'erreur du lecteur.
- Les fichiers réels ne sont jamais commités dans le dépôt.
