package com.example.chess;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.NumberBinding;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.Optional;

public class ChessApplication extends Application {
    private static final String ONE_PLAYER = "1 player (vs bot)";
    private static final String TWO_PLAYERS = "2 players";

    @Override
    public void start(Stage stage) throws IOException {
        Optional<GameSettings> chosen = askForSettings();
        if (chosen.isEmpty()) {
            Platform.exit();
            return;
        }
        showGame(stage, chosen.get());
    }

    /** Builds the game window for the chosen settings. */
    void showGame(Stage stage, GameSettings settings) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(ChessApplication.class.getResource("ChessBoard.fxml"));
        GridPane board = fxmlLoader.load();
        ChessboardController controller = fxmlLoader.getController();
        controller.startGame(settings);

        // Centre the board (with the eval bar beside it) and keep it square, as big as the window allows
        Node evalBar = controller.getEvalBar();
        HBox boardRow = new HBox(8, evalBar, board);
        boardRow.setAlignment(Pos.CENTER);
        boardRow.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane boardArea = new StackPane(boardRow);
        boardArea.setMinSize(0, 0);
        board.setMinSize(0, 0);
        // Leave room for the padding and the eval bar (36 px + 8 px gap)
        NumberBinding boardSize = Bindings.min(
                boardArea.widthProperty().subtract(20 + 44), boardArea.heightProperty().subtract(20));
        board.prefWidthProperty().bind(boardSize);
        board.prefHeightProperty().bind(boardSize);
        board.maxWidthProperty().bind(boardSize);
        board.maxHeightProperty().bind(boardSize);

        BorderPane root = new BorderPane(boardArea);
        root.setRight(controller.getSidePanel());
        root.setStyle("-fx-background-color: #302e2b;");

        Scene scene = new Scene(root, 1200, 850);
        stage.setTitle("Chess");
        stage.setMaximized(true);
        stage.setScene(scene);
        stage.setOnHidden(e -> controller.shutdown());
        stage.show();
    }

    /** The start screen: choose the mode, the bot's difficulty and the timer. */
    private Optional<GameSettings> askForSettings() {
        ChoiceBox<String> mode = new ChoiceBox<>();
        mode.getItems().addAll(ONE_PLAYER, TWO_PLAYERS);
        mode.setValue(ONE_PLAYER);

        ChoiceBox<String> difficulty = new ChoiceBox<>();
        difficulty.getItems().addAll("Easy", "Medium", "Hard", "Extreme");
        difficulty.setValue("Medium");
        difficulty.disableProperty().bind(mode.valueProperty().isEqualTo(TWO_PLAYERS));

        ChoiceBox<String> color = new ChoiceBox<>();
        color.getItems().addAll("White", "Black", "Random");
        color.setValue("White");
        color.disableProperty().bind(mode.valueProperty().isEqualTo(TWO_PLAYERS));

        ChoiceBox<String> time = new ChoiceBox<>();
        time.getItems().addAll("No timer", "1 min", "3 min", "3 | 2", "5 min", "10 min", "15 | 10", "30 min");
        time.setValue("10 min");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(12);
        form.setPadding(new Insets(20));
        form.addRow(0, new Label("Mode:"), mode);
        form.addRow(1, new Label("Bot difficulty:"), difficulty);
        form.addRow(2, new Label("Play as:"), color);
        form.addRow(3, new Label("Timer:"), time);
        Label note = new Label("Extreme is Stockfish at full strength. If you play black, the board is turned around.");
        note.setWrapText(true);
        note.setMaxWidth(320);
        form.add(note, 0, 4, 2, 1);

        Dialog<GameSettings> dialog = new Dialog<>();
        dialog.setTitle("New game");
        dialog.setHeaderText("Choose how you want to play");
        dialog.getDialogPane().setContent(form);
        ButtonType play = new ButtonType("Play", ButtonType.OK.getButtonData());
        dialog.getDialogPane().getButtonTypes().addAll(play, ButtonType.CANCEL);
        dialog.setResultConverter(button -> {
            if (button != play) return null;
            int minutes = 0, increment = 0;
            if (!time.getValue().equals("No timer")) {
                String[] parts = time.getValue().replace(" min", "").split(" \\| ");
                minutes = Integer.parseInt(parts[0].trim());
                increment = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
            }
            boolean vsBot = mode.getValue().equals(ONE_PLAYER);
            char playerColor = 'w';
            if (vsBot && color.getValue().equals("Black")) playerColor = 'b';
            if (vsBot && color.getValue().equals("Random")) playerColor = Math.random() < 0.5 ? 'w' : 'b';
            return new GameSettings(vsBot, difficulty.getValue(), minutes, increment, playerColor);
        });

        Optional<GameSettings> result = dialog.showAndWait();
        if (result.isPresent() && result.get().vsBot()) {
            try {
                Engine.findStockfish();
            } catch (IOException e) {
                Alert alert = new Alert(Alert.AlertType.ERROR, e.getMessage());
                alert.setHeaderText("Stockfish is needed for 1 player mode");
                alert.showAndWait();
                return askForSettings();
            }
        }
        return result;
    }

    public static void main(String[] args) {
        launch();
    }
}
