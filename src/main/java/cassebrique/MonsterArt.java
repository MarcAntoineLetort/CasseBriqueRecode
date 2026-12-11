package cassebrique;

import java.util.List;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;

/**
 * Dessin des monstres extraterrestres et des boules de glace. Quelques formes simples par monstre, des couleurs
 * mises en cache et aucun degrade : l'animation (ecrasement, clignement, battements) ne coute presque rien.
 * Plus un monstre est clair, moins il lui reste de vies (comme les briques resistantes).
 */
final class MonsterArt {
    private MonsterArt() {
    }

    private static final Color[][] BODY = new Color[4][4]; // [type][vies]
    private static final Color[] OUT = new Color[4], WING = new Color[4], GLOW = new Color[4];
    private static final Color EYE = Color.web("#ffffff"), PUPIL = Color.web("#14141c"), MOUTH = Color.web("#2a0a1c");
    private static final Color HOLE = Color.rgb(8, 0, 18, 0.93), HOLE_RING = Color.rgb(185, 125, 255, 0.9);
    private static final double[] SX = new double[8], SY = new double[8];

    static {
        for (int t = 0; t < 4; t++) {
            double h = Monsters.hue(t);
            BODY[t][3] = Color.hsb(h, 0.66, 0.52);
            BODY[t][2] = Color.hsb(h, 0.58, 0.76);
            BODY[t][1] = Color.hsb(h, 0.46, 0.99);
            BODY[t][0] = BODY[t][1];
            OUT[t] = Color.hsb(h, 0.85, 0.22);
            WING[t] = Color.hsb(h, 0.35, 1.0, 0.55);
            GLOW[t] = Color.hsb(h, 0.5, 1.0, 0.13);
        }
    }

    private static double easeOutBack(double t) {
        double c = 1.9;
        double u = t - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    private static void eye(GraphicsContext gc, double x, double y, double r, double ex, double ey) {
        gc.setFill(EYE);
        gc.fillOval(x - r, y - r, 2 * r, 2 * r);
        double l = Math.hypot(ex, ey), k = l > 1e-6 ? Math.min(1, l / 40) * r * 0.45 / l : 0;
        double pr = r * 0.58;
        gc.setFill(PUPIL);
        gc.fillOval(x + ex * k - pr, y + ey * k - pr, 2 * pr, 2 * pr);
    }

    /** Dessine un monstre. balls peut etre null (les yeux regardent alors devant eux). */
    static void draw(GraphicsContext gc, Monster m, List<Ball> balls, double time) {
        draw(gc, m, balls, time, 1.0);
    }

    static void draw(GraphicsContext gc, Monster m, List<Ball> balls, double time, double scale) {
        double px = m.drawX, py = m.drawY;
        double f = m.dying >= 0 ? Math.min(1, m.dying / Monster.DIE_TIME) : 0;
        if (m.dying >= 0) drawHole(gc, px, py, f, scale);
        double sc = (m.popT < 1 ? easeOutBack(m.popT) : 1) * (m.dying >= 0 ? Math.max(0, 1 - f * 1.15) : 1) * scale;
        if (sc <= 0.02) return;

        // ou regardent les yeux : vers la balle la plus proche
        double ex = 0, ey = 0, best = 1e18;
        if (balls != null) {
            for (int i = 0, n = balls.size(); i < n; i++) {
                Ball b = balls.get(i);
                double dx = b.x - px, dy = b.y - py, d = dx * dx + dy * dy;
                if (d < best) {
                    best = d;
                    ex = dx;
                    ey = dy;
                }
            }
        }
        boolean near = best < 60 * 60;

        gc.save();
        gc.translate(px, py);
        gc.scale(sc, sc);
        if (m.dying >= 0) gc.rotate(f * 560);
        if (m.hitT < 0.6) { // ecrasement dans l'axe du coup, puis rebond elastique
            double a = 0.40 * Math.exp(-9 * m.hitT) * Math.cos(26 * m.hitT);
            double deg = Math.toDegrees(Math.atan2(m.hitAy, m.hitAx));
            gc.rotate(deg);
            gc.scale(1 - a, 1 + a * 0.9);
            gc.rotate(-deg);
        }
        double rot = Math.toDegrees(m.visAng);
        gc.rotate(rot);
        gc.scale(m.face, 1);
        // regard dans le repere du monstre
        double c = Math.cos(-m.visAng), s = Math.sin(-m.visAng);
        double lx = (ex * c - ey * s) * m.face, ly = ex * s + ey * c;

        int hp = Math.max(1, Math.min(3, m.hp));
        Color body = BODY[m.type][hp], out = OUT[m.type];
        switch (m.type) {
        case Monster.GLIDER:
            glider(gc, m, body, out, WING[m.type], lx, ly);
            break;
        case Monster.CLIMBER:
            climber(gc, m, body, out, lx, ly);
            break;
        case Monster.GLUTTON:
            glutton(gc, m, body, out, lx, ly, near);
            break;
        default:
            flitter(gc, m, body, out, WING[m.type], GLOW[m.type], lx, ly);
            break;
        }
        if (m.hitT < 0.14) { // flash blanc au moment du coup
            gc.setFill(Color.rgb(255, 255, 255, 0.85 * (1 - m.hitT / 0.14)));
            gc.fillOval(-11, -11, 22, 22);
        }
        gc.restore();
        if (m.hitT < 0.28) { // onde de choc
            double k = m.hitT / 0.28;
            gc.setStroke(Color.rgb(255, 255, 255, 0.7 * (1 - k)));
            gc.setLineWidth(2.2 * (1 - k) + 0.4);
            double r = (9 + 22 * k) * scale;
            gc.strokeOval(px - r, py - r, 2 * r, 2 * r);
        }
    }

    private static void glider(GraphicsContext gc, Monster m, Color body, Color out, Color wing, double lx, double ly) {
        double flap = m.perched ? 0.05 : Math.sin(m.anim * 2.4 + m.id) * 0.38;
        double bob = m.perched ? 0 : Math.sin(m.anim * 2.4 + m.id + 1.2) * 1.0;
        gc.translate(0, bob);
        gc.setStroke(body); // ruban
        gc.setLineWidth(2.4);
        SX[0] = -1;
        SY[0] = 5;
        SX[1] = -3 + Math.sin(m.anim * 3) * 2;
        SY[1] = 10;
        SX[2] = 1 - Math.sin(m.anim * 3 + 1) * 2.4;
        SY[2] = 15;
        gc.strokePolyline(SX, SY, 3);
        gc.setFill(wing); // deux grandes ailes translucides
        gc.setStroke(out);
        gc.setLineWidth(1);
        for (int side = -1; side <= 1; side += 2) {
            SX[0] = side * 3;
            SY[0] = -2;
            SX[1] = side * 17;
            SY[1] = -4 + flap * 11;
            SX[2] = side * 16;
            SY[2] = 3 + flap * 7;
            SX[3] = side * 3;
            SY[3] = 4;
            gc.fillPolygon(SX, SY, 4);
            gc.strokePolygon(SX, SY, 4);
        }
        gc.setFill(body);
        gc.fillOval(-7, -8, 14, 15);
        gc.setStroke(out);
        gc.setLineWidth(1.3);
        gc.strokeOval(-7, -8, 14, 15);
        eye(gc, -2.8, -3.2, 2.7, lx, ly);
        eye(gc, 2.8, -3.2, 2.7, lx, ly);
    }

    private static void climber(GraphicsContext gc, Monster m, Color body, Color out, double lx, double ly) {
        boolean walking = m.attached && m.pauseT <= 0 && m.stun <= 0;
        double ph = m.anim * (walking ? 11 : 3);
        gc.setStroke(body); // queue qui ondule
        gc.setLineWidth(3.2);
        double w = Math.sin(m.anim * 6) * 2.4;
        SX[0] = -9;
        SY[0] = 1;
        SX[1] = -14;
        SY[1] = 2 + w * 0.6;
        SX[2] = -19;
        SY[2] = -w;
        SX[3] = -24;
        SY[3] = 2 + w * 0.5;
        gc.strokePolyline(SX, SY, 4);
        gc.setStroke(out); // pattes
        gc.setLineWidth(2);
        for (int i = 0; i < 4; i++) {
            double bx = i < 2 ? -6.5 : 6.5, sw = Math.sin(ph + i * 1.9) * 2.6;
            gc.strokeLine(bx, 4, bx + sw, 11.5);
            gc.setFill(out);
            gc.fillOval(bx + sw - 1.6, 10.4, 3.2, 2.6);
        }
        gc.setFill(body);
        gc.fillOval(-12.5, -7.5, 25, 14);
        gc.fillOval(6, -9, 11.5, 11.5); // tete
        gc.setStroke(out);
        gc.setLineWidth(1.3);
        gc.strokeOval(-12.5, -7.5, 25, 14);
        gc.strokeOval(6, -9, 11.5, 11.5);
        gc.setFill(out); // taches sur le dos
        gc.fillOval(-7, -5, 3.2, 3.2);
        gc.fillOval(-1.5, -4, 3, 3);
        gc.fillOval(3, -5.5, 2.6, 2.6);
        eye(gc, 13, -5.2, 3.3, lx, ly);
    }

    private static final Color BELLY = Color.rgb(255, 238, 246, 0.42), TONGUE = Color.web("#ff6f9a"), TOOTH = Color.web("#fffdf0"),
            BLUSH = Color.rgb(255, 80, 135, 0.38), DROOL = Color.rgb(190, 235, 255, 0.9);

    private static void glutton(GraphicsContext gc, Monster m, Color body, Color out, double lx, double ly, boolean near) {
        boolean moving = m.attached && m.pauseT <= 0;
        double sw = Math.sin(m.anim * (moving ? 9 : 3)) * 2;
        // pattes courtes terminees par de petits pieds
        gc.setStroke(out);
        gc.setLineWidth(3);
        gc.strokeLine(-5, 8, -6 + sw, 12.5);
        gc.strokeLine(5, 8, 6 - sw, 12.5);
        gc.setFill(out);
        gc.fillOval(-9.2 + sw, 11, 6.4, 3.4);
        gc.fillOval(2.8 - sw, 11, 6.4, 3.4);
        // petite queue pointue et crete dorsale
        double wag = Math.sin(m.anim * 5) * 2;
        SX[0] = -10;
        SY[0] = 1;
        SX[1] = -19;
        SY[1] = -3 + wag;
        SX[2] = -10;
        SY[2] = 6;
        gc.fillPolygon(SX, SY, 3);
        for (int i = 0; i < 3; i++) {
            double bx = -8 + i * 6.5, top = -11.5 * Math.sqrt(Math.max(0, 1 - (bx / 12.5) * (bx / 12.5)));
            SX[0] = bx - 2.6;
            SY[0] = top + 2;
            SX[1] = bx + 2.6;
            SY[1] = top + 2;
            SX[2] = bx + 0.4;
            SY[2] = top - 4.6;
            gc.fillPolygon(SX, SY, 3);
        }
        double puff = m.held != null ? 1.12 : 1; // il gonfle quand il digere
        double gulp = m.gulpT < 0.3 ? Math.sin(m.gulpT / 0.3 * Math.PI) * 0.18 : 0;
        gc.save();
        gc.scale(puff + gulp, puff - gulp * 0.6);
        gc.setFill(body);
        gc.fillOval(-12.5, -11.5, 25, 23);
        gc.setFill(BELLY);
        gc.fillOval(-9, -1.5, 16, 11.5);
        gc.setFill(out); // taches sur le dos
        gc.fillOval(-8.5, -6.5, 3, 3);
        gc.fillOval(-3.5, -9, 2.4, 2.4);
        gc.setStroke(out);
        gc.setLineWidth(1.4);
        gc.strokeOval(-12.5, -11.5, 25, 23);
        gc.setFill(BLUSH);
        gc.fillOval(-9.5, -2.6, 5, 3.2);
        double mo = m.held != null ? 0.12 : (m.gulpT < 0.3 ? 0.9 : (near ? 0.75 : 0.12 + 0.05 * Math.sin(m.anim * 2)));
        double top = 2.5 - 4.5 * mo, h = 2 + 9 * mo, bot = top + h;
        gc.setFill(MOUTH);
        gc.fillOval(2, top, 11.5, h);
        if (mo > 0.3) {
            gc.setFill(TONGUE);
            gc.fillOval(5.2, top + h * 0.5, 6.2, h * 0.46);
            double tl = Math.min(1, mo * 1.3);
            gc.setFill(TOOTH);
            for (int i = 0; i < 2; i++) { // crocs du haut puis du bas
                double fx = 4.6 + i * 4.6;
                SX[0] = fx;
                SY[0] = top + h * 0.2;
                SX[1] = fx + 2.3;
                SY[1] = top + h * 0.2;
                SX[2] = fx + 1.15;
                SY[2] = top + h * 0.2 + 3 * tl;
                gc.fillPolygon(SX, SY, 3);
                double bx = 5.6 + i * 3.8;
                SX[0] = bx;
                SY[0] = bot - h * 0.2;
                SX[1] = bx + 2.1;
                SY[1] = bot - h * 0.2;
                SX[2] = bx + 1.05;
                SY[2] = bot - h * 0.2 - 2.4 * tl;
                gc.fillPolygon(SX, SY, 3);
            }
            if (m.held == null && m.gulpT > 0.3) { // il bave en attendant une balle
                double dr = (m.anim * 9) % 6;
                gc.setFill(DROOL);
                gc.fillOval(10.5, bot - 0.5 + dr, 2, 2.6);
            }
        }
        if (m.held != null) { // la balle est visible dans le ventre
            gc.setFill(m.held.owner == 0 ? Color.rgb(255, 255, 255, 0.95) : Color.rgb(25, 25, 40, 0.95));
            gc.fillOval(-7.5, -1, 9, 9);
            gc.setStroke(Color.rgb(255, 255, 255, 0.5));
            gc.setLineWidth(1);
            gc.strokeOval(-7.5, -1, 9, 9);
        }
        gc.restore();
        // gros yeux surmontes de sourcils fronces
        eye(gc, 3.8, -6.6, 3.4, lx, ly);
        eye(gc, -3.4, -7.2, 3, lx, ly);
        gc.setStroke(out);
        gc.setLineWidth(1.7);
        gc.strokeLine(0.4, -12.2, 7.4, -9.6);
        gc.strokeLine(-7, -11.8, -0.8, -10.9);
    }

    private static void flitter(GraphicsContext gc, Monster m, Color body, Color out, Color wing, Color glow, double lx, double ly) {
        double bob = Math.sin(m.anim * 3.2 + m.id) * 2;
        gc.translate(0, bob);
        gc.setFill(glow);
        gc.fillOval(-15, -15, 30, 30);
        double fl = Math.sin(m.anim * 36 + m.id) * 0.9;
        gc.setFill(wing);
        gc.setStroke(out);
        gc.setLineWidth(0.9);
        for (int side = -1; side <= 1; side += 2) {
            SX[0] = side * 2;
            SY[0] = -3;
            SX[1] = side * 14;
            SY[1] = -12 + fl * 5;
            SX[2] = side * 16;
            SY[2] = -2 + fl * 4;
            SX[3] = side * 3;
            SY[3] = 2;
            gc.fillPolygon(SX, SY, 4);
            gc.strokePolygon(SX, SY, 4);
        }
        gc.setStroke(out); // antennes
        gc.setLineWidth(1.2);
        gc.strokeLine(-2, -7, -5, -13);
        gc.strokeLine(2, -7, 5, -13);
        gc.setFill(out);
        gc.fillOval(-6.6, -14.6, 3, 3);
        gc.fillOval(3.6, -14.6, 3, 3);
        gc.setFill(body);
        gc.fillOval(-8, -8, 16, 16);
        gc.setStroke(out);
        gc.setLineWidth(1.3);
        gc.strokeOval(-8, -8, 16, 16);
        eye(gc, 0, -0.5, 4.6, lx, ly);
    }

    /** Petit trou noir qui aspire le monstre mourant : il grandit vite, puis se referme. */
    private static void drawHole(GraphicsContext gc, double x, double y, double f, double scale) {
        double r = (f < 0.2 ? 17 * f / 0.2 : 17 * (1 - (f - 0.2) / 0.8)) * scale;
        if (r < 0.5) return;
        gc.setFill(HOLE);
        gc.fillOval(x - r, y - r, 2 * r, 2 * r);
        gc.setStroke(HOLE_RING);
        gc.setLineWidth(2);
        double rr = r + 3 * scale;
        gc.strokeOval(x - rr, y - rr, 2 * rr, 2 * rr);
        gc.setStroke(Color.rgb(200, 150, 255, 0.8 * (1 - f)));
        gc.setLineWidth(1.6);
        double a = r * 0.7;
        gc.strokeArc(x - a, y - a, 2 * a, 2 * a, f * 900, 130, ArcType.OPEN);
        gc.strokeArc(x - a, y - a, 2 * a, 2 * a, f * 900 + 180, 130, ArcType.OPEN);
    }

    // ------------------------------------------------------------------ boules de glace

    private static final Color ICE_HALO = Color.rgb(40, 140, 255, 0.22), ICE_HALO_RET = Color.rgb(60, 170, 255, 0.42),
            ICE_CORE = Color.web("#2f8cf0"), ICE_LIGHT = Color.web("#8fd2ff"), ICE_OUT = Color.web("#0b3d85"),
            ICE_SHARD = Color.web("#bfe9ff"), ICE_SPOKE = Color.rgb(255, 255, 255, 0.95),
            ICE_TRAIL = Color.rgb(90, 180, 255, 0.5), ICE_TRAIL_RET = Color.rgb(150, 220, 255, 0.7);

    /**
     * Boule de glace : franchement bleue, herissee de petits cristaux et marquee d'un flocon, pour ne se confondre
     * ni avec une balle classique ni avec un monstre. Halo plus vif une fois renvoyee (c'est alors qu'elle gele).
     */
    static void drawIce(GraphicsContext gc, IceShot s, double time) {
        double x = s.x, y = s.y;
        double l = Math.hypot(s.vx, s.vy);
        if (l > 1) { // trainee bleue derriere
            gc.setStroke(s.returned ? ICE_TRAIL_RET : ICE_TRAIL);
            gc.setLineWidth(6);
            gc.strokeLine(x, y, x - s.vx / l * 20, y - s.vy / l * 20);
        }
        gc.setFill(s.returned ? ICE_HALO_RET : ICE_HALO);
        double gr = s.returned ? 17 : 14;
        gc.fillOval(x - gr, y - gr, 2 * gr, 2 * gr);
        double a = time * 2.4 + s.vx * 0.01;
        gc.setFill(ICE_SHARD); // six cristaux autour de la boule
        gc.setStroke(ICE_OUT);
        gc.setLineWidth(1);
        for (int i = 0; i < 6; i++) {
            double an = a + i * Math.PI / 3, c = Math.cos(an), sn = Math.sin(an);
            SX[0] = x + c * 6 - sn * 2.6;
            SY[0] = y + sn * 6 + c * 2.6;
            SX[1] = x + c * 6 + sn * 2.6;
            SY[1] = y + sn * 6 - c * 2.6;
            SX[2] = x + c * 11.5;
            SY[2] = y + sn * 11.5;
            gc.fillPolygon(SX, SY, 3);
            gc.strokePolygon(SX, SY, 3);
        }
        gc.setFill(ICE_CORE);
        gc.fillOval(x - 8, y - 8, 16, 16);
        gc.setStroke(ICE_OUT);
        gc.setLineWidth(1.6);
        gc.strokeOval(x - 8, y - 8, 16, 16);
        gc.setFill(ICE_LIGHT); // reflet
        gc.fillOval(x - 5.6, y - 6, 6, 4.4);
        gc.setStroke(ICE_SPOKE); // flocon qui tourne
        gc.setLineWidth(1.3);
        for (int i = 0; i < 3; i++) {
            double an = -a * 0.6 + i * Math.PI / 3;
            gc.strokeLine(x + Math.cos(an) * 5.6, y + Math.sin(an) * 5.6, x - Math.cos(an) * 5.6, y - Math.sin(an) * 5.6);
        }
    }
}
