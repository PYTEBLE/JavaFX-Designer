# JavaFX Designer

Ein Programm für Windows, mit dem du Oberflächen zusammenziehst und als FXML exportierst, dem XML-Format von JavaFX.

Die Leinwand zeigt keine Nachbildung: Jede Änderung wird als FXML geschrieben und vom echten `FXMLLoader` geladen. Was du siehst, ist das, was dein Programm später anzeigt.

## Bedienen

- Bausteine aus der Leiste unten ins Fenster ziehen, oder anklicken, um sie in die Auswahl einzufügen.
- Links steht das FXML als Gliederung. Zeilen lassen sich ziehen, um Elemente umzuhängen.
- Rechts stehen die Eigenschaften. „Raum“ legt fest, ob ein Element seinem Inhalt folgt, fest bleibt oder den Platz füllt.
- Die blaue Ecke am Fenster zieht es größer und kleiner, um das Verhalten bei anderen Größen zu prüfen. Die Startgröße ändert sich dabei nicht.
- Der Knopf mit Sonne oder Mond wechselt zwischen heller und dunkler Oberfläche.
- Doppelklick ändert Text direkt. F5 öffnet eine Vorschau zum Ausprobieren.

Vorhandene FXML-Dateien lassen sich öffnen. Eigene Klassen erscheinen als Platzhalter, werden beim Bearbeiten nie ausgeführt und bleiben in der Datei erhalten. XML-Kommentare gehen beim Speichern verloren.

## Bauen

Mit JDK 21 und Maven:

    mvn javafx:run          # starten
    mvn package             # testen und bauen
    ./packaging/windows.ps1 # Programmordner für Windows in dist/

GitHub baut das Windows-Programm bei jedem Pull Request und hängt es an den Lauf an.

## Aufbau

- `model`: Dokument, Bausteinkatalog, FXML lesen und schreiben. Neue Bausteine kommen in `Catalog`.
- `ui`: Leinwand, Bausteinleiste, Gliederung, Eigenschaften, Fenster.
- `Studio`: Zustand, Auswahl und Verlauf. Jede Änderung läuft über `Studio.edit`.

Schriften: Geist und Geist Mono unter der SIL Open Font License. Symbole: Lucide unter der ISC-Lizenz. Die Lizenztexte liegen bei den Dateien.
