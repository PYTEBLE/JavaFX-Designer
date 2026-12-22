# JavaFX Designer

Ein Programm für Windows, mit dem du Oberflächen zusammenziehst und als FXML exportierst, dem XML-Format von JavaFX.

Die Leinwand zeigt keine Nachbildung: Jede Änderung wird als FXML geschrieben und vom echten `FXMLLoader` geladen. Was du siehst, ist das, was dein Programm später anzeigt.

## Bedienen

- Bausteine aus dem Reiter links ins Fenster ziehen, oder anklicken, um sie in die Auswahl einzufügen.
- Links steht das FXML als Gliederung. Zeilen lassen sich ziehen, um Elemente umzuhängen.
- Rechts stehen die Eigenschaften. „Raum“ legt fest, ob ein Element seinem Inhalt folgt, fest bleibt oder den Platz füllt.
- Die blaue Ecke am Fenster zieht es größer und kleiner, um das Verhalten bei anderen Größen zu prüfen. Die Startgröße ändert sich dabei nicht.
- Der Knopf mit Sonne oder Mond wechselt zwischen heller und dunkler Oberfläche.
- Doppelklick ändert Text direkt. F5 öffnet eine Vorschau zum Ausprobieren.

### Mehrere Elemente

Strg und Klick nimmt Elemente zur Auswahl dazu, ebenso ein Rahmen, der vom Hintergrund aus aufgezogen wird. Die Auswahl lässt sich zusammen verschieben, ausrichten, mit gleichen Abständen verteilen, einfärben und in einen Behälter legen.

### Controller und Export

Rechts beim Fenster kreuzt du „Controller hinzufügen“ an, daneben steht ein Namensvorschlag, den du ändern kannst. Bei Knöpfen, Feldern und Menüpunkten heißt das Häkchen „Methode hinzufügen“, weil in JavaFX das ganze Fenster einen Controller hat und die Elemente darin Methoden aufrufen.

„Exportieren“ (Strg E) fragt, was mit soll:

- Einzelne Dateien: FXML, CSS und Controller-Klassen, jedes für sich abwählbar.
- Ganzes Projekt: ein Maven-Projekt mit Startklasse. In IntelliJ öffnen und `Main` starten, oder `mvn javafx:run`. Braucht Java 17 oder neuer.

Ein zweiter Export in denselben Ordner ersetzt FXML und CSS nach Rückfrage. In vorhandenen Controllern ergänzt er nur, was fehlt; `pom.xml`, `Main` und `App` lässt er stehen.

### Diagramme und Symbole

Fünf Diagramme stehen links unter „Diagramme“, ihre Werte trägst du als Text ein, etwa `Umsatz: Jan 12; Feb 18`. Werte eines Kreisdiagramms kann FXML nicht aufnehmen, sie setzt der Controller. Symbole wählst du bei Knöpfen, Beschriftungen, Reitern und Menüs unter „Inhalt“. Sie stehen als Pfad im FXML und brauchen keine Bibliothek.

### Fertige Stile

Die Leiste unten bietet 29 fertige Stile in den Gruppen Hell, Dunkel, Bunt und Besonders. Ein Klick gilt für alle Fenster des Projekts. Der Stil steht als eigener Abschnitt am Anfang von `stil.css`; eigene Angaben folgen dahinter, gehen vor und bleiben beim Wechsel erhalten. Einzeln gefärbte Elemente behalten ihre Farbe, bis du „Eigene Farben lösen“ wählst.

„Als eigenen Stil speichern“ legt den jetzigen Stil samt deinen Änderungen unter `%APPDATA%\JavaFX Designer\stile` ab. Er steht danach in jedem Projekt unter „Eigene“.

Für eigene Elemente gibt es die CSS-Klassen `titel`, `leise`, `haupt`, `leiste` und `flaeche`. Neue Stile kommen in `model/Theme`.

### Gemeinsame Stile

Unter „Aussehen“ gilt eine Änderung für das eine Element, für alle seiner Art („Alle Knöpfe“) oder für eine CSS-Klasse. Gemeinsame Stile haben Zustände, etwa „Maus darauf“ und „Gedrückt“. Sie stehen als `stil.css` neben den FXML-Dateien und gelten in allen Fenstern. Der Reiter „CSS“ links zeigt die Datei und nimmt auch von Hand geschriebenes CSS an.

### Mehrere Fenster

Ein Projekt ist ein Ordner: Jede FXML-Datei darin ist ein Fenster. Das Plus links legt ein weiteres an. Unter „Verhalten“ bekommt ein Knopf ein Zielfenster; in der Vorschau führt ein Klick dorthin. Der Verweis steht als `userData` im FXML und stört beim Laden nicht. Hat der Knopf auch eine Methode, enthält das kopierte Controller-Gerüst den Code zum Wechseln.

### Eigene Bausteine

„Eigener Baustein“ unter „Aufbau“ speichert das gewählte Element samt Inhalt und CSS-Klassen. Es steht danach links ganz oben bei den Bausteinen, in jedem Projekt. Die Dateien liegen unter `%APPDATA%\JavaFX Designer\bausteine`.

### Sicherung

Ungespeicherte Änderungen werden laufend in `%APPDATA%\JavaFX Designer\sicherung` festgehalten, nie in deinen Dateien. Nach einem Absturz bietet die Startseite den letzten Stand an.

Vorhandene FXML-Dateien lassen sich öffnen. Eigene Klassen erscheinen als Platzhalter, werden beim Bearbeiten nie ausgeführt und bleiben in der Datei erhalten. XML-Kommentare gehen beim Speichern verloren.

## Bauen

Mit JDK 21 und Maven:

    mvn javafx:run          # starten
    mvn package             # testen und bauen
    ./packaging/windows.ps1 # Programmordner für Windows in dist/

GitHub baut das Windows-Programm bei jedem Pull Request und hängt es an den Lauf an.

## Aufbau

- `model`: Dokument, Bausteinkatalog, FXML lesen und schreiben. Neue Bausteine kommen in `Catalog`.
- `ui`: Leinwand, Bausteine, Stilleiste, Gliederung, Eigenschaften, Fenster.
- `Studio`: Zustand, Auswahl und Verlauf. Jede Änderung läuft über `Studio.edit`.
- `Exporter`: Dateien oder Maven-Projekt schreiben.
- `Project`, `Blocks`, `Styles`, `Backup`: Ordner öffnen, eigene Bausteine und Stile, Sicherung.

Schriften: Geist und Geist Mono unter der SIL Open Font License. Symbole: Lucide unter der ISC-Lizenz. Die Lizenztexte liegen bei den Dateien.
