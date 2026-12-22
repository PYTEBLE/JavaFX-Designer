package designer;

import java.nio.file.Path;

/** Der Ordner für das, was keinem Projekt gehört: eigene Bausteine und Sicherungen. */
final class Home {
    private Home() {}

    static Path dir(String name) {
        String set = System.getProperty("designer.daten"), appData = System.getenv("APPDATA");
        Path base = set != null ? Path.of(set) : appData != null ? Path.of(appData, "JavaFX Designer") : Path.of(System.getProperty("user.home"), ".local", "share", "javafx-designer");
        return base.resolve(name);
    }
}
