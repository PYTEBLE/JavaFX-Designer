package designer;

import designer.ui.Shell;
import java.io.File;
import java.util.List;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.text.Font;
import javafx.stage.Screen;
import javafx.stage.Stage;

public final class App extends Application {
    @Override
    public void start(Stage stage) throws Exception {
        loadFonts();
        Studio studio = new Studio(Shell.template("leer"));
        Shell shell = new Shell(stage, studio);
        var area = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(shell, Math.min(1480, area.getWidth() * 0.94), Math.min(920, area.getHeight() * 0.9));
        stage.setScene(scene);
        stage.setMinWidth(760);
        stage.setMinHeight(540);
        stage.getIcons().add(new Image(App.class.getResourceAsStream("/designer/icon.png")));
        stage.setOnCloseRequest(e -> {
            if (!shell.saveFirst()) e.consume();
        });
        shell.showStart(true);
        stage.show();
        List<String> files = getParameters().getUnnamed();
        if (!files.isEmpty()) shell.open(new File(files.get(0)));
    }

    public static void loadFonts() {
        for (String f : List.of("Familjen-400", "Familjen-600", "Familjen-700", "Sometype-400", "Sometype-600")) {
            Font.loadFont(App.class.getResourceAsStream("/designer/fonts/" + f + ".ttf"), 12);
        }
    }
}
