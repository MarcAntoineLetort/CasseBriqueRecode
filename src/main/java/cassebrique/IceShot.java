package cassebrique;

/**
 * Boule de glace lancee par une brique "projectiles de glace". Tant qu'elle n'a pas ete renvoyee, elle rebondit sur les
 * briques et les murs non mortels comme une balle classique et suit legerement la raquette visee ; une fois renvoyee
 * par une raquette, elle gele la premiere brique rencontree.
 */
final class IceShot {
    static final double R = 8; // rayon de collision

    double x, y, vx, vy, t;
    boolean returned; // renvoyee par une raquette : elle gele alors la premiere brique rencontree
    int target;       // index de la raquette qu'elle suit legerement avant son premier renvoi (hote uniquement)
    double aim;       // decalage vise sur la raquette, en fraction de sa demi-longueur (evite que les trois arrivent au meme point)

    IceShot(double x, double y, double vx, double vy) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }
}
