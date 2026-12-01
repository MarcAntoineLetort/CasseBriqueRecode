package cassebrique;

/** Boule de glace lancee par une brique "projectiles de glace" : gele les briques qu'elle touche une fois renvoyee. */
final class IceShot {
    double x, y, vx, vy, t;
    boolean returned; // renvoyee par une raquette : elle gele alors la premiere brique rencontree

    IceShot(double x, double y, double vx, double vy) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
    }
}
