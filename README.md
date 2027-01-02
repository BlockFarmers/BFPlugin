# BFPlugin

Plugin principal du serveur BlockFarmers (Paper / Purpur 1.21+, Java 21).

## Fonctionnalité 1 : boîte aux lettres (/mail)

Permet d'envoyer des objets à un joueur, même hors ligne ou avec l'inventaire plein.
Les objets sont stockés dans MariaDB, liés à l'UUID premium du joueur, et récupérés via le menu `/mail`.

### Commandes

| Commande | Description | Permission |
|---|---|---|
| `/mail` | Ouvre sa boîte aux lettres | `bfplugin.mail` (tout le monde) |
| `/mail send <joueur> [quantité] [raison]` | Envoie une copie de l'objet en main | `bfplugin.mail.admin` |
| `/mail give <joueur> <modèle\|objet> [quantité] [raison]` | Envoie un modèle enregistré ou un objet vanilla. Utilisable depuis la console (votes, boutiques, crates…) | `bfplugin.mail.admin` |
| `/mail template save <nom>` | Enregistre l'objet en main comme modèle (fonctionne avec les objets ItemsAdder) | `bfplugin.mail.admin` |
| `/mail template delete <nom>` | Supprime un modèle | `bfplugin.mail.admin` |
| `/mail template list` | Liste les modèles | `bfplugin.mail.admin` |
| `/mail reload` | Recharge la config et les modèles | `bfplugin.mail.admin` |

Exemples :

```
/mail give PenTaist diamond 64 Récompense de vote
/mail template save epee_event        (en tenant l'objet ItemsAdder en main)
/mail give PenTaist epee_event 1 Gagnant de l'event
```

Les grandes quantités sont découpées en piles (200 diamants = 64 + 64 + 64 + 8).

### Sécurité anti-duplication

Chaque objet est supprimé de la base **avant** d'être donné, et seul l'appel qui a réellement
supprimé la ligne donne l'objet. Les doubles clics et l'utilisation simultanée sur plusieurs
serveurs ne peuvent donc pas dupliquer d'objets. Si un objet ne rentre finalement pas
(inventaire modifié entre-temps, déconnexion), il est remis dans la boîte aux lettres.

## Fonctionnalité 2 : commandes utilitaires

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/furnace` | `/four`, `/smelt`, `/fours` | Cuit l'objet tenu en main, ou tout le contenu de la shulker tenue en main | `bfplugin.furnace` |
| `/furnace all` | | Cuit tout ce qui peut l'être dans l'inventaire | `bfplugin.furnace` |
| `/condense` | `/blocs`, `/blocks`, `/bloc`, `/block` | Transforme les minerais de l'inventaire en blocs | `bfplugin.condense` |
| `/grindstone` | `/meule`, `/grind` | Ouvre une meule | `bfplugin.grindstone` |
| `/stonecutter` | `/tailleur` | Ouvre un tailleur de pierre | `bfplugin.stonecutter` |
| `/nv` | `/nightvision`, `/visionnocturne` | Active ou désactive la vision nocturne, sans limite de durée | `bfplugin.nightvision` |

Ces 5 permissions sont réservées aux OP par défaut : donne-les avec LuckPerms aux grades concernés.

- **/furnace** utilise les recettes du four classique (vanilla + datapacks) et donne l'expérience
  comme un vrai four (désactivable : `furnace.give-experience`). Les objets renommés, enchantés,
  ItemsAdder, ainsi que les outils et armures ne sont jamais cuits. `/furnace all` ne touche pas aux shulkers.
- **/condense** : pépites → lingots, puis lingots/gemmes/minerais bruts → blocs (charbon, fer, or,
  cuivre, diamant, émeraude, lapis, redstone, netherite, fer/or/cuivre brut). Liste modifiable dans
  `condense.recipes`. Seuls les objets vanilla non modifiés sont pris en compte.
- Si l'inventaire est plein, le surplus tombe aux pieds du joueur.
- **/grindstone** et **/stonecutter** ouvrent les interfaces vanilla : les objets laissés dedans
  sont rendus à la fermeture.
- **/nv** : le choix est gardé après une mort, un seau de lait, un totem ou une reconnexion.
  Si le joueur perd la permission, l'effet est retiré à sa prochaine connexion ou réapparition.
- **Bouton « + » de JEI** : sans commande ni permission, les joueurs qui ont le mod JEI peuvent remplir la grille
  (table de craft, `/craft`, inventaire) avec leurs propres objets. Maj + clic remplit au maximum.
  Les fonctions de triche de JEI ne sont pas prises en charge.

## Installation

### 1. Base de données

```sql
CREATE DATABASE blockfarmers CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'bfplugin'@'%' IDENTIFIED BY 'un_mot_de_passe_solide';
GRANT ALL PRIVILEGES ON blockfarmers.* TO 'bfplugin'@'%';
FLUSH PRIVILEGES;
```

Les tables `bf_mail` et `bf_mail_templates` sont créées automatiquement au démarrage.

### 2. Compilation

Prérequis : JDK 21 et Maven (ou IntelliJ IDEA, qui inclut Maven).

```
mvn clean package
```

Le plugin se trouve ensuite dans `target/BFPlugin-1.4.0.jar`.

Adapte la version de `paper-api` dans `pom.xml` à la version de ton serveur si besoin.

### 3. Serveur

1. Place le `.jar` dans `plugins/` du serveur Purpur et démarre-le une première fois.
   Le serveur télécharge automatiquement HikariCP et le driver MariaDB.
2. Remplis la section `database` de `plugins/BFPlugin/config.yml`.
3. Redémarre le serveur.

## Remarques

- **Proxy** : le transfert d'UUID (modern forwarding Velocity ou ip-forward BungeeCord) doit être
  activé pour que les UUID du serveur soient bien les UUID premium.
- **Joueurs hors ligne** : un joueur doit s'être connecté au moins une fois sur ce serveur
  pour recevoir un objet (son UUID est récupéré depuis le cache du serveur).
- **EssentialsX** possède aussi une commande `/mail`. En cas de conflit, ajoute `mail` dans
  `disabled-commands` du config d'Essentials. `/bfplugin:mail` fonctionne dans tous les cas.
- **EssentialsX** possède aussi `/condense`, `/grindstone` et `/stonecutter`. EssentialsX laisse
  normalement la priorité aux autres plugins ; sinon, ajoute-les dans `disabled-commands`.
  `/bfplugin:condense` etc. fonctionnent dans tous les cas.
- **config.yml** : au premier démarrage de la 1.1.0, le fichier passe en version 3. Tes réglages
  actuels sont conservés et les sections `furnace`, `condense` et les nouveaux messages sont ajoutés
  (l'ancien fichier est sauvegardé dans `config-ancien-v2.yml`).
- **config.yml** : la 1.2.0 passe le fichier en version 4 de la même façon, pour ajouter les messages de `/nv`.
  La 1.4.0 le passe en version 5, pour les messages de `/furnace` sur une shulker.
- **ProAntiTab** : ajoute `mail` (et `recompenses`), ainsi que les nouvelles commandes et leurs alias, dans la liste `global` sur Purpur et sur le proxy.
