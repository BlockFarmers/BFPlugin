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

Le plugin se trouve ensuite dans `target/BFPlugin-1.0.0.jar`.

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
- **ProAntiTab** : ajoute `mail` (et `recompenses`) dans la liste `global` sur Purpur et sur le proxy.
