package cassebrique;

/** Parametres modifiables depuis le menu (sauvegardes dans le fichier de sauvegarde). Aucune dependance a JavaFX. */
final class Settings {
    /** Frequences proposees pour les bonus aleatoires (chance qu'une brique normale cassee en laisse tomber un). */
    static final double[] DROP_STEPS = { 0, 0.05, 0.10, 0.14, 0.20, 0.30, 0.45, 0.60 };
    static final int DROP_DEFAULT = 3; // 14 %, la valeur d'origine
    static final int MIN_LIVES = 1, MAX_LIVES = 9;

    int dropIdx = DROP_DEFAULT;
    boolean ballAccel = true;            // la balle accelere au fil des rebonds
    int startLives = Rules.LIVES;
    boolean fairBonus;                   // duel : memes bonus aleatoires pour les deux joueurs

    double dropChance() {
        return DROP_STEPS[dropIdx];
    }

    /** Nombre maximum de vies (le bonus "balle en plus" ne depasse pas ce total). */
    int maxLives() {
        return Math.max(Rules.MAX_LIVES, startLives);
    }

    void reset() {
        dropIdx = DROP_DEFAULT;
        ballAccel = true;
        startLives = Rules.LIVES;
        fairBonus = false;
    }

    String dropText() {
        double d = dropChance();
        return d <= 0 ? "Aucun" : Math.round(d * 100) + " %";
    }
}
