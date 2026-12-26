package cassebrique;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/** Mode match : victoires de la session et bouton MATCH du menu, choix du nombre de parties, recapitulatif. */
final class MatchScreen {
    private MatchScreen() {
    }

    static void drawMenuExtras(GraphicsContext gc, Game g, boolean guest) {
        // victoires de la session, a gauche des onglets
        Theme.center(gc, "VICTOIRES (session)", 130, Game.TAB_Y + 6, Theme.TINY, Theme.GOLD);
        String s = "Blanc " + g.wins[0] + "  -  " + g.wins[1] + " Noir";
        if (g.wins[2] > 0) s += "  (" + g.wins[2] + " nul" + (g.wins[2] > 1 ? "s" : "") + ")";
        Theme.center(gc, s, 130, Game.TAB_Y + 27, Theme.SMALL_BOLD, Theme.WHITE);
        // bouton MATCH, a droite des onglets (l'invite ne choisit pas)
        if (guest) gc.setGlobalAlpha(0.45);
        Renderer.button(gc, Game.MB_X, Game.MB_Y, Game.MB_W, Game.MB_H, g.hoverMatch);
        Theme.center(gc, "MATCH", Game.MB_X + Game.MB_W / 2, Game.MB_Y + Game.MB_H / 2, Theme.MED, Theme.GOLD);
        gc.setGlobalAlpha(1);
    }

    static void drawChoice(GraphicsContext gc, Game g) {
        gc.setFill(Color.rgb(4, 5, 13, 0.55));
        gc.fillRect(0, 0, Game.W, Game.H);
        Theme.center(gc, "MATCH", Game.W / 2, 90, Theme.BIG, Theme.GOLD);
        Theme.center(gc, "Des niveaux tir\u00e9s au hasard, tous diff\u00e9rents. Combien de parties ?", Game.W / 2, 190,
                Theme.MED, Theme.WHITE);
        for (int i = 0; i < Game.MATCH_SIZES.length; i++) {
            double x = i == 0 ? Game.MC0_X : Game.MC1_X;
            Renderer.button(gc, x, Game.MC_Y, Game.MC_W, Game.MC_H, g.hoverMatchSize == i);
            Theme.center(gc, Game.MATCH_SIZES[i] + " PARTIES", x + Game.MC_W / 2, Game.MC_Y + Game.MC_H / 2, Theme.HUD, Theme.WHITE);
        }
        Theme.center(gc, "Le grand gagnant : le plus de parties gagn\u00e9es, puis le plus de points en cas d'\u00e9galit\u00e9.",
                Game.W / 2, 400, Theme.SMALL, Theme.SOFT);
        Renderer.button(gc, Game.BACK_X, Game.NAV_Y, Game.BACK_W, Game.PAGE_H, g.hoverBack);
        Theme.center(gc, "< Retour", Game.BACK_X + Game.BACK_W / 2, Game.NAV_Y + Game.PAGE_H / 2, Theme.SMALL_BOLD, Theme.WHITE);
    }

    static void drawRecap(GraphicsContext gc, Game g) {
        gc.setFill(Color.rgb(4, 5, 13, 0.82));
        gc.fillRect(0, 0, Game.W, Game.H);
        Theme.center(gc, "R\u00c9CAPITULATIF DU MATCH", Game.W / 2, 45, Theme.BIG, Theme.GOLD);

        header(gc, 92);
        double y = 126;
        int n = 1;
        for (int[] r : g.matchResults) {
            gc.setFill(Color.rgb(255, 255, 255, n % 2 == 0 ? 0.04 : 0.09));
            gc.fillRoundRect(100, y - 15, 760, 30, 8, 8);
            Theme.left(gc, n + ".  " + Levels.get(r[0]).name, 120, y, Theme.SMALL, Theme.WHITE);
            Theme.center(gc, String.valueOf(r[2]), 500, y, Theme.SMALL_BOLD, Theme.WHITE);
            Theme.center(gc, String.valueOf(r[3]), 620, y, Theme.SMALL_BOLD, Theme.WHITE);
            Theme.center(gc, name(r[1]), 760, y, Theme.SMALL_BOLD, r[1] < 0 ? Theme.DIM : Theme.GOLD);
            y += 33;
            n++;
        }
        gc.setStroke(Color.rgb(255, 210, 74, 0.8));
        gc.setLineWidth(2);
        gc.strokeLine(100, y - 12, 860, y - 12);
        Theme.left(gc, "Points au total", 120, y + 6, Theme.SMALL_BOLD, Theme.GOLD);
        Theme.center(gc, String.valueOf(g.matchPoints(0)), 500, y + 6, Theme.MED, Theme.GOLD);
        Theme.center(gc, String.valueOf(g.matchPoints(1)), 620, y + 6, Theme.MED, Theme.GOLD);

        int w = g.matchWinner();
        String t = w < 0 ? "\u00c9GALIT\u00c9 PARFAITE !" : "GRAND GAGNANT : " + name(w).toUpperCase() + " !";
        Theme.center(gc, t, Game.W / 2, 525, Theme.BIG, Theme.GOLD);
        Theme.center(gc, "Parties gagn\u00e9es : Blanc " + g.matchWins(0) + "  -  " + g.matchWins(1) + " Noir", Game.W / 2, 568,
                Theme.MED, Theme.WHITE);
        Theme.center(gc, "ESPACE ou clic : retour au menu", Game.W / 2, 612, Theme.SMALL, Theme.SOFT);
    }

    private static void header(GraphicsContext gc, double y) {
        Theme.left(gc, "Niveau", 120, y, Theme.TINY, Theme.SOFT);
        Theme.center(gc, "Points BLANC", 500, y, Theme.TINY, Theme.SOFT);
        Theme.center(gc, "Points NOIR", 620, y, Theme.TINY, Theme.SOFT);
        Theme.center(gc, "Vainqueur", 760, y, Theme.TINY, Theme.SOFT);
    }

    private static String name(int player) {
        return player == 0 ? "Blanc" : (player == 1 ? "Noir" : "Nul");
    }
}
