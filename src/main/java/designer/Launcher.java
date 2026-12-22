package designer;

/** Startet über eine Klasse ohne JavaFX-Bezug, damit das Programm auch vom Klassenpfad läuft. */
public final class Launcher {
    public static void main(String[] args) {
        App.launch(App.class, args);
    }
}
