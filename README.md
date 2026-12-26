# Casse-Brique v3 — Java 21, réseau, nouveaux décors

## Lancer / compiler

* **Dev (Eclipse / IntelliJ / ligne de commande)** : JDK 21 + Maven. `mvn javafx:run` lance le jeu.
Eclipse : *Import > Existing Maven Projects*. Sans Maven : télécharger le SDK JavaFX 21 (gluonhq.com/products/javafx)
et ajouter aux VM arguments : `--module-path "C:\\javafx-sdk-21\\lib" --add-modules javafx.controls,javafx.media`
(classe principale `cassebrique.Main`).
Depuis amélioration du pom :
-Clic droit sur ton projet casse-brique (et non sur la classe Main).
-Sélectionne Run As > Maven build....
-Dans l'onglet Main, repère le champ Goals
-Saisis simplement : javafx:run (ou clean package avant de générer un exécutable)
-Dans l'onglet JRE, vérifie que tu utilises bien ton JDK 21.
-Clique sur Run.
* **Tes fichiers .wav existants** : les mettre dans `src/main/resources/cassebrique/sounds/` (3 nouveaux sons fournis :
`rainbow.wav`, `swap.wav`, `lava.wav`, simples à remplacer).

## Envoyer le jeu à quelqu'un (sans qu'il installe Java)

* Sur Windows, avec JDK 21 + Maven : double-clic sur `package-windows.bat`. (il faut d'abord avoir passé un Maven build avec un clean package)
Il produit `dist\\CasseBrique\\` (Java + JavaFX inclus, \~150 Mo) : **zipper ce dossier, l'envoyer, la personne
décompresse et lance `CasseBrique.exe`**. Aucune installation. (Installateur classique possible avec WiX, voir le .bat.)

## Jouer en réseau

Menu > onglet **2 JOUEURS** > **JOUER EN RÉSEAU**.

* Joueur 1 : *Héberger* (il est BLANC) ; l'écran affiche son adresse IP et le port (TCP 5757).
* Joueur 2 : *Rejoindre* (il est NOIR) ; tape l'adresse (Ctrl+V pour coller).
* Une fois connectés, l'hôte choisit le niveau 2 joueurs ; chacun joue à la souris.
* Même réseau local : rien d'autre. Par Internet : redirection du port TCP 5757 sur la box de l'hôte, ou VPN gratuit
(Tailscale, ZeroTier, Radmin VPN). Les deux ordinateurs doivent avoir la même version du jeu.
* L'hôte fait tourner toute la partie ; l'invité reçoit \~60 images/s (sa propre raquette reste fluide, sans retard).

## Niveaux : nouveautés

* `soloFull("nom", ...)` : briques collées au plafond et aux deux murs (largeur adaptée au nombre de colonnes) ;
`.` pour les espaces. `solo(...)` garde les marges habituelles (jusqu'à 15 colonnes).
* Nouveaux caractères : `y` malus jaune (tête de mort), `a` arc-en-ciel, `x` échange, `l` balle de lave, `v` ivresse.

## Décors et briques (v3.1)

* 4 décors tirés au hasard à chaque partie : espace, Mars, aurore boréale, océan alien.
* Les briques normales ont une seule teinte par décor ; plus elles sont foncées, plus elles résistent (1, 2 ou 3 coups).
Les teintes sont dans `Brick.java` (`NORMAL\_HUE`, `NORMAL\_SAT`, `NORMAL\_BRIGHT`).
* Adresse réseau : Retour arrière efface un caractère, Suppr efface tout.

## Paramètres, monstres, glace (v3.2)

* Menu > **PARAMÈTRES** : fréquence des bonus aléatoires (0 % possible), accélération de la balle, vies au départ,
bonus aléatoires équitables (2 joueurs), réinitialisation. Les réglages sont sauvegardés. En réseau, ceux de l'hôte comptent.
* Nouveaux caractères de niveau : `E` brique animal extraterrestre (libère un monstre), `j` projectiles de glace.
* Nouveaux sons (remplaçables) : `ice\_shot.wav`, `monster\_spawn.wav`, `monster\_hit.wav`, `monster\_die.wav`, `gulp.wav`.

