package cassebrique;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/** Ecran "Parametres" : frequence des bonus, acceleration de la balle, vies de depart, bonus equitables, reinitialisation. */
final class SettingsScreen {
    private SettingsScreen() {
    }

    static void draw(GraphicsContext gc, Game g) {
        Settings s = g.settings;
        gc.setFill(Color.rgb(4, 5, 13, 0.55));
        gc.fillRect(0, 0, Game.W, Game.H);
        Theme.center(gc, "PARAM\u00c8TRES", Game.W / 2, 50, Theme.BIG, Color.hsb(210, 0.45, 1));

        row(gc, 0, "Bonus al\u00e9atoires", "ceux qui tombent des briques normales (14 % = normal, 0 = aucun)");
        stepper(gc, g, 0, 1, s.dropText(), s.dropIdx > 0, s.dropIdx < Settings.DROP_STEPS.length - 1);
        row(gc, 1, "Acc\u00e9l\u00e9ration de la balle", "la balle va de plus en plus vite au fil des rebonds");
        toggle(gc, g, 2, s.ballAccel, "activ\u00e9e", "d\u00e9sactiv\u00e9e");
        row(gc, 2, "Vies au d\u00e9part", "nombre de balles de chaque joueur");
        stepper(gc, g, 3, 4, String.valueOf(s.startLives), s.startLives > Settings.MIN_LIVES, s.startLives < Settings.MAX_LIVES);
        row(gc, 3, "Bonus al\u00e9atoires \u00e9quitables", "2 joueurs : m\u00eames bonus, au m\u00eame rang de brique cass\u00e9e");
        toggle(gc, g, 5, s.fairBonus, "activ\u00e9s", "d\u00e9sactiv\u00e9s");

        double[] r = Game.setRect(6);
        Renderer.button(gc, r[0], r[1], r[2], r[3], g.hoverSet == 6);
        Theme.center(gc, "R\u00e9initialiser les param\u00e8tres", r[0] + r[2] / 2, r[1] + r[3] / 2, Theme.MED, Theme.WHITE);
        Theme.center(gc, "En r\u00e9seau, ce sont les param\u00e8tres de l'h\u00f4te qui comptent.", Game.W / 2, 568, Theme.SMALL, Theme.SOFT);

        Renderer.button(gc, Game.BACK_X, Game.NAV_Y, Game.BACK_W, Game.PAGE_H, g.hoverBack);
        Theme.center(gc, "< Retour", Game.BACK_X + Game.BACK_W / 2, Game.NAV_Y + Game.PAGE_H / 2, Theme.SMALL_BOLD, Theme.WHITE);
    }

    private static void row(GraphicsContext gc, int i, String title, String sub) {
        double y = Game.SET_ROW0 + i * Game.SET_ROW_STEP;
        gc.setFill(Color.rgb(120, 170, 255, 0.07));
        gc.fillRoundRect(40, y - 34, 880, 68, 14, 14);
        Theme.left(gc, title, 60, y - 11, Theme.MED, Theme.WHITE);
        Theme.leftFit(gc, sub, 60, y + 14, Theme.SMALL, Theme.SOFT, 520);
    }

    private static void stepper(GraphicsContext gc, Game g, int minus, int plus, String value, boolean canMinus, boolean canPlus) {
        arrowButton(gc, Game.setRect(minus), "-", g.hoverSet == minus && canMinus, canMinus);
        arrowButton(gc, Game.setRect(plus), "+", g.hoverSet == plus && canPlus, canPlus);
        double[] a = Game.setRect(minus), b = Game.setRect(plus);
        Theme.center(gc, value, (a[0] + a[2] + b[0]) / 2, a[1] + a[3] / 2, Theme.MED, Theme.GOLD);
    }

    private static void arrowButton(GraphicsContext gc, double[] r, String label, boolean hover, boolean enabled) {
        if (!enabled) gc.setGlobalAlpha(0.35);
        Renderer.button(gc, r[0], r[1], r[2], r[3], hover);
        Theme.center(gc, label, r[0] + r[2] / 2, r[1] + r[3] / 2, Theme.HUD, Theme.WHITE);
        gc.setGlobalAlpha(1);
    }

    private static void toggle(GraphicsContext gc, Game g, int id, boolean on, String onText, String offText) {
        double[] r = Game.setRect(id);
        boolean hover = g.hoverSet == id;
        gc.setFill(Color.rgb(120, 170, 255, hover ? 0.22 : 0.10));
        gc.fillRoundRect(r[0], r[1], r[2], r[3], 12, 12);
        gc.setStroke(Color.rgb(160, 190, 255, hover ? 0.95 : 0.5));
        gc.setLineWidth(2);
        gc.strokeRoundRect(r[0], r[1], r[2], r[3], 12, 12);
        double bx = r[0] + 12, by = r[1] + (r[3] - 24) / 2;
        gc.setFill(on ? Color.rgb(125, 255, 154, 0.9) : Color.rgb(255, 255, 255, 0.12));
        gc.fillRoundRect(bx, by, 24, 24, 7, 7);
        gc.setStroke(Color.rgb(230, 240, 255, 0.85));
        gc.setLineWidth(1.5);
        gc.strokeRoundRect(bx, by, 24, 24, 7, 7);
        if (on) {
            gc.setStroke(Color.web("#10241a"));
            gc.setLineWidth(3);
            gc.strokeLine(bx + 5, by + 12.5, bx + 10, by + 18);
            gc.strokeLine(bx + 10, by + 18, bx + 19, by + 6);
        }
        Theme.left(gc, on ? onText : offText, r[0] + 48, r[1] + r[3] / 2, Theme.MED, on ? Theme.GREEN : Theme.SOFT);
    }
}
