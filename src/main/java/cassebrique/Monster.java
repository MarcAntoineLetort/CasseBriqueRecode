package cassebrique;

/** Monstre extraterrestre (donnees seulement ; le comportement est dans Monsters, le dessin dans MonsterArt). */
final class Monster {
    static final int GLIDER = 0, CLIMBER = 1, GLUTTON = 2, FLITTER = 3;
    static final double DIE_TIME = 0.6; // duree de l'animation du trou noir

    int id, type, hp = 3;
    double x, y, vx, vy;
    double face = 1;           // 1 = regarde vers l'avant, -1 = demi-tour (passe par 0 : le monstre se retourne en douceur)
    double drawX, drawY;       // position affichee : suit (x, y) de tres pres, ce qui adoucit les contournements de coins
    double anim;               // horloge d'animation
    double popT;               // 0 -> 1 : apparition
    double hitT = 99;          // temps depuis le dernier coup (ecrasement / flash)
    double hitAx, hitAy;       // axe du dernier coup
    double stun, hurtCd, tpCd, eatCd, jumpGrace, pauseT, aiT;
    double dying = -1;         // >= 0 : animation du trou noir
    double heading;            // virevoltant : direction de vol
    double visAng;             // angle d'affichage (les grimpeurs tournent en douceur aux angles)
    boolean attached;          // grimpeur accroche a une brique
    int dx, dy = 1;            // direction de la surface (vers la brique) ; (0,1) = marche sur le dessus
    int tx = 1, ty;            // sens de deplacement le long de la surface
    boolean perched;           // planeur pose sur une brique
    Brick perch, support;
    double px;                 // abscisse de la brique sous le planeur (pour la suivre si elle bouge)
    Ball held;                 // glouton : balle avalee
    double holdT;              // temps depuis qu'il a avale la balle
    double gulpT = 99;         // animation d'avalement

    /** Fait suivre la position affichee ; si l'ecart est grand (teleportation, nouvelle image reseau tres differente) on saute. */
    void smooth(double dt) {
        double dx = x - drawX, dy = y - drawY;
        if (dx * dx + dy * dy > 1600 || popT < 1) {
            drawX = x;
            drawY = y;
        } else {
            double k = 1 - Math.exp(-28 * dt);
            drawX += dx * k;
            drawY += dy * k;
        }
        boolean crawler = type == CLIMBER || type == GLUTTON;
        double tgt = crawler && attached ? Math.atan2(-this.dx, this.dy) : 0; // les pattes pointent vers la surface
        double da = Math.atan2(Math.sin(tgt - visAng), Math.cos(tgt - visAng));
        visAng += da * (1 - Math.exp(-16 * dt));
        double want;
        if (crawler && attached) want = (tx * Math.cos(visAng) + ty * Math.sin(visAng)) < 0 ? -1 : 1;
        else want = vx < -6 ? -1 : (vx > 6 ? 1 : (face < 0 ? -1 : 1));
        face += (want - face) * (1 - Math.exp(-18 * dt));
    }

    boolean holding() {
        return held != null;
    }
}
