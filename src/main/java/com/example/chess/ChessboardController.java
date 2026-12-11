package com.example.chess;

import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicInteger;

public class ChessboardController implements Initializable {

    @FXML
    private GridPane chessboardGrid;
    private Pane previousCheckKing;
    private ChessPiece[][] chessboard = new ChessPiece[8][8];
    private ChessPiece draggedPiece;
    private int draggedPieceOriginalRow;
    private int draggedPieceOriginalCol;
    private boolean isWhiteTurn = true;
    int pRow;
    int pCol;

    @FXML
    private Label checkmateLabel = new Label();

    @FXML
    private Button newGameButton; // Add this for the "New Game" button

    // ---- Game mode, bot and timer ----
    private GameSettings settings = new GameSettings(false, "Medium", 0, 0, 'w');
    private boolean gameOver = false;
    private boolean flipped = false; // true when you play black against the bot: black is at the bottom
    // Castling is allowed until the king or that rook moves (or the rook is captured)
    private boolean castleWhiteKingSide = true, castleWhiteQueenSide = true;
    private boolean castleBlackKingSide = true, castleBlackQueenSide = true;
    private int[] enPassantSquare; // the square a pawn can capture onto by en passant, or null
    private int fullMoveNumber = 1;
    private Engine botEngine;
    private Engine analysisEngine;
    private long whiteMillis;
    private long blackMillis;
    private boolean clockStarted = false;
    private long lastTick;
    private Timeline clockTimeline;

    // ---- Side panel and eval bar ----
    private final VBox sidePanel = new VBox(12);
    private final StackPane evalBar = new StackPane();
    private final DoubleProperty whiteShare = new SimpleDoubleProperty(0.5);
    private final Label evalLabel = new Label("0.0");
    private final Label whiteClock = new Label();
    private final Label blackClock = new Label();
    private final Label statusLabel = new Label();
    private final ToggleButton evalButton = new ToggleButton("Eval bar");
    private final ToggleButton topMovesButton = new ToggleButton("Top moves");
    private final VBox topMovesBox = new VBox(8);
    private final Label[] topMoveLabels = new Label[4];

    // ---- Analysis results, written by the engine thread and shown by a UI timer ----
    private final AtomicInteger pendingStops = new AtomicInteger();
    private volatile String analysisFen;
    private final String[] analysisScores = new String[4];
    private final double[] analysisWhiteShares = new double[4];
    private final String[] analysisLines = new String[4];
    private volatile int analysisDepth;
    private boolean analysing = false;
    private Timeline analysisTimeline;
    @Override
    public void initialize(URL url, ResourceBundle resourceBundle) {
        // The board is built in startGame, once we know which way round it goes
    }


    private void setupChessboardGrid() {
        String[][] initialState = {
                {"br", "bn", "bb", "bq", "bk", "bb", "bn", "br"},
                {"bp", "bp", "bp", "bp", "bp", "bp", "bp", "bp"},
                {null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null},
                {null, null, null, null, null, null, null, null},
                {"wp", "wp", "wp", "wp", "wp", "wp", "wp", "wp"},
                {"wr", "wn", "wb", "wq", "wk", "wb", "wn", "wr"}
        };

        // Make the 8 columns and rows share the board's size equally, so the board fills its space
        for (int i = 0; i < 8; i++) {
            javafx.scene.layout.ColumnConstraints column = new javafx.scene.layout.ColumnConstraints();
            column.setPercentWidth(12.5);
            chessboardGrid.getColumnConstraints().add(column);
            javafx.scene.layout.RowConstraints rowConstraint = new javafx.scene.layout.RowConstraints();
            rowConstraint.setPercentHeight(12.5);
            chessboardGrid.getRowConstraints().add(rowConstraint);
        }

        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                Pane square = new Pane();
                square.setMinSize(0, 0);
                square.setPrefSize(100, 100);

                Color fill = ((row + col) % 2 == 0) ? Color.BLANCHEDALMOND : Color.BURLYWOOD;
                square.setStyle("-fx-background-color: #" + fill.toString().substring(2));


                chessboardGrid.add(square, screen(col), screen(row));

                String piece = initialState[row][col];
                if (piece != null) {
                    Image image = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/pieces/" + piece + ".png")));
                    ImageView imageView = new ImageView(image);
                    imageView.setFitWidth(50);  // Set appropriate size
                    imageView.setFitHeight(50);

                    ChessPiece chessPiece = new ChessPiece(piece, row, col, imageView);
                    chessboard[row][col] = chessPiece;

                    setupPieceDragAndDrop(chessPiece);

                    square.getChildren().add(imageView);

                    imageView.fitWidthProperty().bind(square.widthProperty());
                    imageView.fitHeightProperty().bind(square.heightProperty());
                }
            }
        }
    }

    private ChessPiece getKing(char player) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                if (piece != null && piece.getType().equals(player + "k")) {
                    return piece;
                }
            }
        }
        return null;
    }

    private List<int[]> getPathToKing(ChessPiece checkingPiece, ChessPiece king) {
        List<int[]> path = new ArrayList<>();

        int rowDirection = Integer.compare(king.getRow(), checkingPiece.getRow());
        int colDirection = Integer.compare(king.getCol(), checkingPiece.getCol());

        int currentRow = checkingPiece.getRow() + rowDirection;
        int currentCol = checkingPiece.getCol() + colDirection;

        while (currentRow != king.getRow() || currentCol != king.getCol()) {
            path.add(new int[]{currentRow, currentCol});
            currentRow += rowDirection;
            currentCol += colDirection;
        }

        return path;
    }

    private boolean isSquareUnderAttack(int targetRow, int targetCol, char opponentColor) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                // Check if the piece belongs to the opponent
                if (piece != null && piece.getType().charAt(0) == opponentColor) {
                    if (canPieceAttack(piece, targetRow, targetCol)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }


    private boolean canPieceAttack(ChessPiece piece, int targetRow, int targetCol) {
        int rowDiff = Math.abs(piece.getRow() - targetRow);
        int colDiff = Math.abs(piece.getCol() - targetCol);

        switch (piece.getType().charAt(1)) { // Determine piece type (e.g., 'wq' for white queen)
            case 'p': // Pawn
                if (piece.getType().charAt(0) == 'w') {
                    // White pawns attack diagonally upward
                    return rowDiff == 1 && colDiff == 1 && (targetRow < piece.getRow());
                } else {
                    // Black pawns attack diagonally downward
                    return rowDiff == 1 && colDiff == 1 && (targetRow > piece.getRow());
                }
            case 'r': // Rook
                return (rowDiff == 0 || colDiff == 0) && isPathClear(piece, targetRow, targetCol);
            case 'b': // Bishop
                return rowDiff == colDiff && isPathClear(piece, targetRow, targetCol);
            case 'q': // Queen
                return (rowDiff == colDiff || rowDiff == 0 || colDiff == 0) && isPathClear(piece, targetRow, targetCol);
            case 'k': // King
                return rowDiff <= 1 && colDiff <= 1;
            case 'n': // Knight
                return (rowDiff == 2 && colDiff == 1) || (rowDiff == 1 && colDiff == 2);
            default:
                return false;
        }
    }


    private boolean isPathClear(ChessPiece piece, int targetRow, int targetCol) {
        int rowStep = Integer.compare(targetRow, piece.getRow());
        int colStep = Integer.compare(targetCol, piece.getCol());

        int currentRow = piece.getRow() + rowStep;
        int currentCol = piece.getCol() + colStep;

        while (currentRow != targetRow || currentCol != targetCol) {
            if (chessboard[currentRow][currentCol] != null) {
                return false; // Path is blocked
            }
            currentRow += rowStep;
            currentCol += colStep;
        }
        return true;
    }


    private boolean canBypassCheck(ChessPiece king, ChessPiece checkingPiece) {
        // Check if the king can move out of check
        for (int row = king.getRow() - 1; row <= king.getRow() + 1; row++) {
            for (int col = king.getCol() - 1; col <= king.getCol() + 1; col++) {
                if (row >= 0 && row < 8 && col >= 0 && col < 8) {
                    if (isValidMove(king, row, col) && !isSquareUnderAttack(row, col, checkingPiece.getType().charAt(0))) {
                        return true;
                    }
                }
            }
        }

        // Check if any other piece can capture the checking piece
        char opponentColor = checkingPiece.getType().charAt(0) == 'w' ? 'b' : 'w';
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece currentPiece = chessboard[row][col];
                if (currentPiece != null && currentPiece.getType().charAt(0) == opponentColor) {
                    if (isValidMove(currentPiece, checkingPiece.getRow(), checkingPiece.getCol())) {
                        return true;
                    }
                }
            }
        }

        // Check if any piece can block the check
        List<int[]> pathToKing = getPathToKing(checkingPiece, king);
        for (int[] square : pathToKing) {
            for (int row = 0; row < 8; row++) {
                for (int col = 0; col < 8; col++) {
                    ChessPiece currentPiece = chessboard[row][col];
                    if (currentPiece != null && currentPiece.getType().charAt(0) == opponentColor) {
                        if (isValidMove(currentPiece, square[0], square[1])) {
                            return true;
                        }
                    }
                }
            }
        }

        return false;
    }

    private boolean isCheck(ChessPiece piece, int newRow, int newCol) {
        // Get the opponent's king
        ChessPiece opponentKing = getOpponentKing(piece.getType().charAt(0));
        System.out.println("opponentKing: " + opponentKing.getType() + " at " + opponentKing.getRow() + ", " + opponentKing.getCol());

        // 1. Direct check
        if (isValidMove(piece, opponentKing.getRow(), opponentKing.getCol())) {
            highlightKingSquare(opponentKing);
            return true;
        }

        // Check if the king is still under attack due to other pieces
        if (isSquareUnderAttack(opponentKing.getRow(), opponentKing.getCol(), piece.getType().charAt(0))) {
            highlightKingSquare(opponentKing);
            return true;
        }

        // 2. Discovered check
        // Temporarily move the piece
        ChessPiece temp = chessboard[newRow][newCol];
        chessboard[newRow][newCol] = piece;
        chessboard[piece.getRow()][piece.getCol()] = null;
        int originalRow = piece.getRow();
        int originalCol = piece.getCol();
        piece.setRow(newRow);
        piece.setCol(newCol);

        // Check if any of the current player's pieces can attack the opponent's king
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece currentPiece = chessboard[row][col];
                if (currentPiece != null && currentPiece.getType().charAt(0) == piece.getType().charAt(0)
                        && isValidMove(currentPiece, opponentKing.getRow(), opponentKing.getCol())) {
                    // Undo the move
                    chessboard[originalRow][originalCol] = piece;
                    chessboard[newRow][newCol] = temp;
                    piece.setRow(originalRow);
                    piece.setCol(originalCol);
                    highlightKingSquare(opponentKing);
                    return true;
                }
            }
        }

        // Undo the move
        chessboard[originalRow][originalCol] = piece;
        chessboard[newRow][newCol] = temp;
        piece.setRow(originalRow);
        piece.setCol(originalCol);

        // Only remove the highlight if it's the opponent's turn and their king is no longer under attack
        char opponentColor = piece.getType().charAt(0) == 'w' ? 'b' : 'w';
        if (!isSquareUnderAttack(opponentKing.getRow(), opponentKing.getCol(), opponentColor)) {
            removeCheckHighlight(opponentKing);
        }

        return false;
    }

    private void highlightKingSquare(ChessPiece king) {
        System.out.println("King position: Row = " + king.getRow() + ", Col = " + king.getCol());
        Pane kingSquare = getSquare(king.getRow(), king.getCol());
        previousCheckKing = kingSquare;
        pRow = king.getRow();
        pCol = king.getCol();
        System.out.println("King's square found.");
        kingSquare.setStyle("-fx-background-color: red;");

    }

    private void removeCheckHighlight(ChessPiece king) {
        if(previousCheckKing != null)
            if ((pRow + pCol) % 2 == 0) {
                previousCheckKing.setStyle("-fx-background-color: BLANCHEDALMOND;"); // White square
            } else {
                previousCheckKing.setStyle("-fx-background-color: BURLYWOOD;"); // Black square
            }
    }


    private ChessPiece getOpponentKing(char player) {
        char opponent = player == 'w' ? 'b' : 'w';
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                if (piece != null && piece.getType().equals(opponent + "k")) {
                    return piece;
                }
            }
        }
        return null;
    }

    private void showAvailableMoves(ChessPiece piece) {
        List<int[]> availableMoves = new ArrayList<>();
        int row = piece.getRow();
        int col = piece.getCol();

        // Check all possible moves for the piece
        for (int newRow = 0; newRow < 8; newRow++) {
            for (int newCol = 0; newCol < 8; newCol++) {
                if (isValidMove(piece, newRow, newCol)) {
                    availableMoves.add(new int[]{newRow, newCol});
                }
            }
        }

        // Highlight the available moves
        for (int[] move : availableMoves) {
            int newRow = move[0];
            int newCol = move[1];

            Pane square = getSquare(newRow, newCol);
            if (square != null) {
                Rectangle highlight = new Rectangle();
                highlight.setFill(Color.rgb(0, 255, 0, 0.5));
                highlight.widthProperty().bind(square.widthProperty());
                highlight.heightProperty().bind(square.heightProperty());
                square.getChildren().add(highlight);
            }

        }
    }


    private void setupPieceDragAndDrop(ChessPiece chessPiece) {
        ImageView imageView = chessPiece.getImageView();
        // Let the whole square grab the piece, not just the visible pixels of the image
        imageView.setPickOnBounds(true);

        final double[] mouseAnchorX = new double[1];
        final double[] mouseAnchorY = new double[1];

        // Floating effect on press
        ScaleTransition scaleUp = new ScaleTransition(Duration.millis(200), imageView);
        scaleUp.setToX(1.2);
        scaleUp.setToY(1.2);

        ScaleTransition scaleDown = new ScaleTransition(Duration.millis(200), imageView);
        scaleDown.setToX(1.0);
        scaleDown.setToY(1.0);

        // When mouse is pressed, apply floating effect and show available moves
        imageView.setOnMousePressed(event -> {

            draggedPiece = chessPiece;
            draggedPieceOriginalRow = chessPiece.getRow();
            draggedPieceOriginalCol = chessPiece.getCol();
            if (isBlocked(chessPiece)) {
                return; // not this piece's turn to move, or the game is over
            }
            scaleUp.play();
            mouseAnchorX[0] = event.getSceneX() - imageView.getTranslateX();
            mouseAnchorY[0] = event.getSceneY() - imageView.getTranslateY();

            // Remove the piece from its current square
            Pane currentSquare = getSquare(draggedPieceOriginalRow, draggedPieceOriginalCol);
            currentSquare.toFront();

            // Show available moves
            showAvailableMoves(chessPiece);

        });

        // When mouse is dragged, follow the cursor
        imageView.setOnMouseDragged(event -> {
            double newTranslateX = event.getSceneX() - mouseAnchorX[0];
            double newTranslateY = event.getSceneY() - mouseAnchorY[0];
            imageView.setTranslateX(newTranslateX);
            imageView.setTranslateY(newTranslateY);
        });

        // When mouse is released, snap to the nearest valid position
        imageView.setOnMouseReleased(event -> {
            scaleDown.play(); // Reset the size

            // Calculate the nearest column and row
            // Convert the mouse position to board coordinates (the board may be centred and resized)
            javafx.geometry.Point2D local = chessboardGrid.sceneToLocal(event.getSceneX(), event.getSceneY());
            double cellWidth = chessboardGrid.getWidth() / 8;
            double cellHeight = chessboardGrid.getHeight() / 8;

            int newCol = screen((int) Math.floor(local.getX() / cellWidth));
            int newRow = screen((int) Math.floor(local.getY() / cellHeight));

            if (isBlocked(chessPiece) || newRow < 0 || newRow >= 8 || newCol < 0 || newCol >= 8
                    || !isValidMove(chessPiece, newRow, newCol)) {
                newRow = draggedPieceOriginalRow;
                newCol = draggedPieceOriginalCol;

            }

            applyMove(chessPiece, draggedPieceOriginalRow, draggedPieceOriginalCol, newRow, newCol, null);
        });
    }

    /** Pieces the person can't move right now: the bot's pieces, or anything once the game is over. */
    private boolean isBlocked(ChessPiece piece) {
        return gameOver || (settings.vsBot() && piece.getType().charAt(0) != settings.playerColor());
    }

    /**
     * Moves a piece on the board and on screen, then handles promotion, check, the end of the game, the clocks,
     * the analysis and the bot's reply. If from and to are the same square, the piece is just put back.
     * promotion is "q", "r", "b" or "n" for the bot; null asks the person.
     */
    private void applyMove(ChessPiece chessPiece, int draggedPieceOriginalRow, int draggedPieceOriginalCol,
                           int targetRow, int targetCol, String promotion) {
            ImageView imageView = chessPiece.getImageView();
            boolean moved = targetRow != draggedPieceOriginalRow || targetCol != draggedPieceOriginalCol;
            char moverColor = chessPiece.getType().charAt(0);
            char pieceKind = chessPiece.getType().charAt(1);
            boolean castling = moved && pieceKind == 'k' && Math.abs(targetCol - draggedPieceOriginalCol) == 2;
            boolean enPassant = moved && pieceKind == 'p' && targetCol != draggedPieceOriginalCol
                    && chessboard[targetRow][targetCol] == null;

            chessboard[draggedPieceOriginalRow][draggedPieceOriginalCol] = null;
            chessboard[targetRow][targetCol] = chessPiece;
            chessPiece.setRow(targetRow);
            chessPiece.setCol(targetCol);

            imageView.setTranslateX(0);
            imageView.setTranslateY(0);

            for (Node node : chessboardGrid.getChildren()) {
                if (node instanceof Pane) {
                    Pane square = (Pane) node;
                    square.getChildren().removeIf(child -> child instanceof Rectangle);
                }
            }


            Pane currentSquare = getSquare(draggedPieceOriginalRow, draggedPieceOriginalCol);
            Pane newSquare = getSquare(targetRow, targetCol);

            if (currentSquare != null) {
                currentSquare.getChildren().remove(imageView);
            }

            if (newSquare != currentSquare) {
                isWhiteTurn = !isWhiteTurn;
            }

            // Get image view of the target piece
            ImageView targetPieceImageView = null;
            if (newSquare != null && newSquare.getChildren().size() > 0) {
                targetPieceImageView = (ImageView) newSquare.getChildren().get(0);
            }

            // Remove the target piece from the board
            if (targetPieceImageView != null) {
                    newSquare.getChildren().remove(targetPieceImageView);
            }

            if (newSquare != null) {
                newSquare.getChildren().add(imageView);
            }

            if (!moved) {
                return;
            }

            if (castling) {
                // Move the rook to the other side of the king
                int rookFrom = targetCol > draggedPieceOriginalCol ? 7 : 0;
                int rookTo = targetCol > draggedPieceOriginalCol ? 5 : 3;
                ChessPiece rook = chessboard[targetRow][rookFrom];
                chessboard[targetRow][rookFrom] = null;
                chessboard[targetRow][rookTo] = rook;
                rook.setCol(rookTo);
                getSquare(targetRow, rookFrom).getChildren().remove(rook.getImageView());
                getSquare(targetRow, rookTo).getChildren().add(rook.getImageView());
            }
            if (enPassant) {
                // The captured pawn is beside where this pawn started
                ChessPiece captured = chessboard[draggedPieceOriginalRow][targetCol];
                chessboard[draggedPieceOriginalRow][targetCol] = null;
                if (captured != null) {
                    getSquare(draggedPieceOriginalRow, targetCol).getChildren().remove(captured.getImageView());
                }
            }
            updateCastlingRights(draggedPieceOriginalRow, draggedPieceOriginalCol, targetRow, targetCol);
            // After a two-square pawn move, the next player may capture it en passant
            enPassantSquare = (pieceKind == 'p' && Math.abs(targetRow - draggedPieceOriginalRow) == 2)
                    ? new int[]{(targetRow + draggedPieceOriginalRow) / 2, targetCol} : null;

            // Promote after the pawn's image is on its new square, so the promoted piece is not overwritten
            if (chessPiece.getType().charAt(1) == 'p') {
                handlePawnPromotion(chessPiece, promotion);
            }
            if (moverColor == 'b') {
                fullMoveNumber++;
            }

            // Clear the old check highlight, then highlight the king of the side to move if it is in check
            removeCheckHighlight(null);
            previousCheckKing = null;
            char sideToMove = isWhiteTurn ? 'w' : 'b';
            if (isKingInCheck(sideToMove)) {
                System.out.println("Check!");
                highlightKingSquare(getKing(sideToMove));
            }

            if (isCheckmate(isWhiteTurn ? 'w' : 'b')) {
                endGame();
                handleCheckmate(isWhiteTurn ? 'b' : 'w');
                return;
            }
            if (!hasAnyLegalMove(sideToMove)) {
                endGame();
                showResult("Stalemate", "Stalemate! The game is a draw.");
                return;
            }

            afterMove(moverColor);
    }

    private boolean isKingInCheck(char playerColor) {
        ChessPiece king = getKing(playerColor);
        if (king == null) return false;

        char opponentColor = (playerColor == 'w') ? 'b' : 'w';
        return isSquareUnderAttack(king.getRow(), king.getCol(), opponentColor);
    }

    private boolean isValidMove(ChessPiece piece, int newRow, int newCol) {
        if (!isWithinBounds(newRow, newCol)) {
            return false;
        }

        if (!isPlayerTurn(piece)) {
            return false;
        }

        ChessPiece targetPiece = chessboard[newRow][newCol];
        if (isFriendlyFire(piece, targetPiece)) {
            return false;
        }

        // Temporarily make the move
        ChessPiece temp = chessboard[newRow][newCol];
        int originalRow = piece.getRow();
        int originalCol = piece.getCol();
        // En passant: the captured pawn is beside the moving pawn, not on the target square
        boolean enPassant = piece.getType().charAt(1) == 'p' && newCol != originalCol && temp == null;
        ChessPiece enPassantPawn = enPassant ? chessboard[originalRow][newCol] : null;
        if (enPassant) chessboard[originalRow][newCol] = null;

        chessboard[originalRow][originalCol] = null;
        chessboard[newRow][newCol] = piece;
        piece.setRow(newRow);
        piece.setCol(newCol);

        boolean isKingSafe = !isKingInCheck(piece.getType().charAt(0));

        if (enPassant) chessboard[originalRow][newCol] = enPassantPawn;
        chessboard[newRow][newCol] = temp;
        chessboard[originalRow][originalCol] = piece;
        piece.setRow(originalRow);
        piece.setCol(originalCol);

        if (!isKingSafe) {
            return false;
        }

        switch (piece.getType().charAt(1)) {
            case 'p': // Pawn
                return isValidPawnMove(piece, newRow, newCol, targetPiece);
            case 'r': // Rook
                return isValidRookMove(piece, newRow, newCol);
            case 'n': // Knight
                return isValidKnightMove(piece, newRow, newCol);
            case 'b': // Bishop
                return isValidBishopMove(piece, newRow, newCol);
            case 'q': // Queen
                return isValidQueenMove(piece, newRow, newCol);
            case 'k': // King
                return isValidKingMove(piece, newRow, newCol);
            default:
                return false;
        }
    }

    private boolean isWithinBounds(int row, int col) {
        return row >= 0 && row < 8 && col >= 0 && col < 8;
    }

    private boolean isPlayerTurn(ChessPiece piece) {
        return (isWhiteTurn && piece.getType().charAt(0) == 'w') || (!isWhiteTurn && piece.getType().charAt(0) == 'b');
    }

    private boolean isFriendlyFire(ChessPiece piece, ChessPiece targetPiece) {
        return targetPiece != null && targetPiece.getType().charAt(0) == piece.getType().charAt(0);
    }

    private boolean isValidPawnMove(ChessPiece piece, int newRow, int newCol, ChessPiece targetPiece) {
        int direction = piece.getType().charAt(0) == 'w' ? -1 : 1;
        int startRow = piece.getType().charAt(0) == 'w' ? 6 : 1;

        if (newCol == piece.getCol() && newRow == piece.getRow() + direction) {
            return targetPiece == null;
        }

        if (newCol == piece.getCol() && piece.getRow() == startRow && newRow == piece.getRow() + 2 * direction) {
            return targetPiece == null && chessboard[piece.getRow() + direction][newCol] == null;
        }

        if (Math.abs(newCol - piece.getCol()) == 1 && newRow == piece.getRow() + direction) {
            if (targetPiece == null && enPassantSquare != null
                    && enPassantSquare[0] == newRow && enPassantSquare[1] == newCol) {
                return true; // en passant
            }
            return targetPiece != null && targetPiece.getType().charAt(0) != piece.getType().charAt(0);
        }

        return false;
    }

    private boolean isValidRookMove(ChessPiece piece, int newRow, int newCol) {
        if (newRow != piece.getRow() && newCol != piece.getCol()) {
            return false;
        }
        return isPathClear(piece.getRow(), piece.getCol(), newRow, newCol);
    }

    private boolean isValidKnightMove(ChessPiece piece, int newRow, int newCol) {
        int rowDiff = Math.abs(newRow - piece.getRow());
        int colDiff = Math.abs(newCol - piece.getCol());
        return (rowDiff == 2 && colDiff == 1) || (rowDiff == 1 && colDiff == 2);
    }

    private boolean isValidBishopMove(ChessPiece piece, int newRow, int newCol) {
        if (Math.abs(newRow - piece.getRow()) != Math.abs(newCol - piece.getCol())) {
            return false;
        }
        return isPathClear(piece.getRow(), piece.getCol(), newRow, newCol);
    }

    private boolean isValidQueenMove(ChessPiece piece, int newRow, int newCol) {
        if (newRow != piece.getRow() && newCol != piece.getCol() &&
                Math.abs(newRow - piece.getRow()) != Math.abs(newCol - piece.getCol())) {
            return false;
        }
        return isPathClear(piece.getRow(), piece.getCol(), newRow, newCol);
    }

    private boolean isValidKingMove(ChessPiece piece, int newRow, int newCol) {
        int rowDiff = Math.abs(newRow - piece.getRow());
        int colDiff = Math.abs(newCol - piece.getCol());
        if (rowDiff == 0 && colDiff == 2) {
            return canCastle(piece, newCol > piece.getCol());
        }
        return rowDiff <= 1 && colDiff <= 1;
    }

    /** Castling: the king moves two squares toward a rook, which jumps over it. */
    private boolean canCastle(ChessPiece king, boolean kingSide) {
        char color = king.getType().charAt(0);
        int homeRow = color == 'w' ? 7 : 0;
        if (king.getRow() != homeRow || king.getCol() != 4) return false;

        boolean allowed = color == 'w'
                ? (kingSide ? castleWhiteKingSide : castleWhiteQueenSide)
                : (kingSide ? castleBlackKingSide : castleBlackQueenSide);
        if (!allowed) return false;

        int rookCol = kingSide ? 7 : 0;
        ChessPiece rook = chessboard[homeRow][rookCol];
        if (rook == null || !rook.getType().equals(color + "r")) return false;

        // Every square between the king and the rook must be empty
        for (int col = Math.min(4, rookCol) + 1; col < Math.max(4, rookCol); col++) {
            if (chessboard[homeRow][col] != null) return false;
        }

        // The king can't castle out of check or through an attacked square (the landing square is checked by isValidMove)
        char opponent = color == 'w' ? 'b' : 'w';
        int step = kingSide ? 1 : -1;
        return !isSquareUnderAttack(homeRow, 4, opponent) && !isSquareUnderAttack(homeRow, 4 + step, opponent);
    }

    /** A king or rook moving from its starting square, or a rook captured there, ends that castling right. */
    private void updateCastlingRights(int fromRow, int fromCol, int toRow, int toCol) {
        for (int[] square : new int[][]{{fromRow, fromCol}, {toRow, toCol}}) {
            int row = square[0], col = square[1];
            if (row == 7 && (col == 4 || col == 7)) castleWhiteKingSide = false;
            if (row == 7 && (col == 4 || col == 0)) castleWhiteQueenSide = false;
            if (row == 0 && (col == 4 || col == 7)) castleBlackKingSide = false;
            if (row == 0 && (col == 4 || col == 0)) castleBlackQueenSide = false;
        }
    }

    private boolean isPathClear(int startRow, int startCol, int endRow, int endCol) {
        int rowStep = Integer.compare(endRow, startRow);
        int colStep = Integer.compare(endCol, startCol);

        int currentRow = startRow + rowStep;
        int currentCol = startCol + colStep;

        while (currentRow != endRow || currentCol != endCol) {
            if (chessboard[currentRow][currentCol] != null) {
                return false; // Path is obstructed
            }
            currentRow += rowStep;
            currentCol += colStep;
        }

        return true;
    }

    /** Board row/column to screen row/column and back: the same unless the board is flipped. */
    private int screen(int index) {
        return flipped ? 7 - index : index;
    }

    private Pane getSquare(int row, int col) {
        for (Node node : chessboardGrid.getChildren()) {
            if (GridPane.getRowIndex(node) == screen(row) && GridPane.getColumnIndex(node) == screen(col)) {
                return (Pane) node;
            }
        }
        return null;
    }

    private void handlePawnPromotion(ChessPiece pawn, String promotion) {
        if ((pawn.getType().charAt(0) == 'w' && pawn.getRow() == 0) ||
                (pawn.getType().charAt(0) == 'b' && pawn.getRow() == 7)) {
            if (promotion != null) {
                promotePawn(pawn, promotion);
            } else {
                promptPromotion(pawn);
            }
        }
    }

    private void promptPromotion(ChessPiece pawn) {
        // Example using JavaFX ChoiceDialog
        List<String> options = List.of("Queen", "Rook", "Bishop", "Knight");
        ChoiceDialog<String> dialog = new ChoiceDialog<>("Queen", options);
        dialog.setTitle("Pawn Promotion");
        dialog.setHeaderText("Promote your pawn!");
        dialog.setContentText("Choose a piece:");

        // Closing the dialog without choosing promotes to a queen
        String choice = dialog.showAndWait().orElse("Queen");
        {
            switch (choice) {
                case "Queen" -> promotePawn(pawn, "q");
                case "Rook" -> promotePawn(pawn, "r");
                case "Bishop" -> promotePawn(pawn, "b");
                case "Knight" -> promotePawn(pawn, "n");
            }
        }
    }

    private void promotePawn(ChessPiece pawn, String newPieceType) {
        char playerColor = pawn.getType().charAt(0); // 'w' or 'b'
        String newType = playerColor + newPieceType; // e.g., "wq" for white queen

        ChessPiece promotedPiece = new ChessPiece(newType, pawn.getRow(), pawn.getCol(), createPieceImage(newType));

        chessboard[pawn.getRow()][pawn.getCol()] = promotedPiece;

        Pane square = getSquare(pawn.getRow(), pawn.getCol());
        if (square != null) {
            square.getChildren().clear();

            square.getChildren().add(promotedPiece.getImageView());
            promotedPiece.getImageView().fitWidthProperty().bind(square.widthProperty());
            promotedPiece.getImageView().fitHeightProperty().bind(square.heightProperty());
        }

        setupPieceDragAndDrop(promotedPiece);

    }

    private boolean isCheckmate(char playerColor) {
        if (!isKingInCheck(playerColor)) {
            return false; // Not checkmate if king is not in check
        }

        // Check if any legal move can get the king out of check
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                if (piece != null && piece.getType().charAt(0) == playerColor) {
                    for (int newRow = 0; newRow < 8; newRow++) {
                        for (int newCol = 0; newCol < 8; newCol++) {
                            if (isValidMove(piece, newRow, newCol) && !isKingInCheckAfterMove(piece, newRow, newCol)) {
                                return false; // Not checkmate if a valid move exists
                            }
                        }
                    }
                }
            }
        }

        return true; // Checkmate if no legal moves can save the king
    }

    private void restartApplication() {
        Platform.runLater(() -> {
            try {
                // 1. Get the current stage
                Stage currentStage = (Stage) chessboardGrid.getScene().getWindow();

                // 2. Stop this game's clock and engines
                shutdown();

                // 3. Start a new game in a new window (this shows the start screen again)
                ChessApplication newApp = new ChessApplication();
                Stage newStage = new Stage();
                newApp.start(newStage);

                // 4. Close the old window
                currentStage.close();

            } catch (Exception e) {
                e.printStackTrace(); // Handle exceptions appropriately
            }
        });
    }
    private void handleCheckmate(char winner) {
        showResult("Checkmate!", winner == 'w' ? "White wins!" : "Black wins!");
    }

    private void showResult(String title, String message) {
        statusLabel.setText(message);
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();

        restartApplication();
    }

    private boolean isKingInCheckAfterMove(ChessPiece piece, int newRow, int newCol) {
        // Temporarily make the move
        ChessPiece temp = chessboard[newRow][newCol];
        int originalRow = piece.getRow();
        int originalCol = piece.getCol();
        chessboard[originalRow][originalCol] = null;
        chessboard[newRow][newCol] = piece;
        piece.setRow(newRow);
        piece.setCol(newCol);

        boolean kingInCheck = isKingInCheck(piece.getType().charAt(0));

        // Undo the move
        chessboard[newRow][newCol] = temp;
        chessboard[originalRow][originalCol] = piece;
        piece.setRow(originalRow);
        piece.setCol(originalCol);

        return kingInCheck;
    }

    private ImageView createPieceImage(String type) {
        Image image = new Image(Objects.requireNonNull(getClass().getResourceAsStream("/pieces/" + type + ".png")));
        ImageView imageView = new ImageView(image);
        imageView.setFitWidth(100);
        imageView.setFitHeight(100);
        return imageView;
    }

    private boolean hasAnyLegalMove(char playerColor) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                if (piece != null && piece.getType().charAt(0) == playerColor) {
                    for (int newRow = 0; newRow < 8; newRow++) {
                        for (int newCol = 0; newCol < 8; newCol++) {
                            if (isValidMove(piece, newRow, newCol)) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    // ===================== Game setup =====================

    /** Called once the start screen has been answered. */
    public void startGame(GameSettings settings) {
        this.settings = settings;
        flipped = settings.vsBot() && settings.playerColor() == 'b';
        setupChessboardGrid();
        whiteMillis = settings.minutes() * 60_000L;
        blackMillis = settings.minutes() * 60_000L;
        buildEvalBar();
        buildSidePanel();

        if (settings.vsBot()) {
            try {
                botEngine = new Engine();
                configureBot();
            } catch (java.io.IOException e) {
                statusLabel.setText(e.getMessage());
            }
        }

        if (settings.minutes() > 0) {
            clockTimeline = new Timeline(new KeyFrame(Duration.millis(100), e -> tickClock()));
            clockTimeline.setCycleCount(Timeline.INDEFINITE);
            clockTimeline.play();
        }
        updateClocks();
        updateStatus();
        if (isBotTurn()) {
            requestBotMove(); // you chose black, so the bot opens
        }
    }

    private boolean isBotTurn() {
        return settings.vsBot() && !gameOver && (isWhiteTurn ? 'w' : 'b') != settings.playerColor();
    }

    public Node getSidePanel() {
        return sidePanel;
    }

    public Node getEvalBar() {
        return evalBar;
    }

    /** Stops the clock and closes Stockfish. Called when the window closes or a new game starts. */
    public void shutdown() {
        gameOver = true;
        if (clockTimeline != null) clockTimeline.stop();
        if (analysisTimeline != null) analysisTimeline.stop();
        if (botEngine != null) {
            botEngine.close();
            botEngine = null;
        }
        if (analysisEngine != null) {
            analysisEngine.close();
            analysisEngine = null;
        }
    }

    private void endGame() {
        gameOver = true;
        if (clockTimeline != null) clockTimeline.stop();
        if (botEngine != null) botEngine.send("stop");
        updateClocks();
    }

    /** Runs after every real move: clocks, status text, analysis, and the bot's reply. */
    private void afterMove(char moverColor) {
        if (settings.minutes() > 0) {
            // The clocks start with white's first move; after that each move earns the increment
            if (clockStarted) {
                if (moverColor == 'w') whiteMillis += settings.incrementSeconds() * 1000L;
                else blackMillis += settings.incrementSeconds() * 1000L;
            }
            clockStarted = true;
            lastTick = System.nanoTime();
        }
        updateClocks();
        updateStatus();
        updateAnalysis();
        if (isBotTurn()) {
            requestBotMove();
        }
    }

    // ===================== Side panel =====================

    private void buildSidePanel() {
        sidePanel.setPadding(new Insets(16));
        sidePanel.setPrefWidth(380);
        sidePanel.setMinWidth(320);
        sidePanel.setStyle("-fx-background-color: #262421;");

        Label title = new Label(settings.vsBot() ? "1 player vs bot (" + settings.difficulty() + ")" : "2 players");
        title.setStyle("-fx-text-fill: white; -fx-font-size: 18px; -fx-font-weight: bold;");
        statusLabel.setStyle("-fx-text-fill: #d0d0d0; -fx-font-size: 14px;");
        statusLabel.setWrapText(true);

        String buttonStyle = "-fx-font-size: 13px; -fx-padding: 6 12;";
        evalButton.setStyle(buttonStyle);
        topMovesButton.setStyle(buttonStyle);
        evalButton.setOnAction(e -> analysisToggled());
        topMovesButton.setOnAction(e -> analysisToggled());
        Button newGame = new Button("New game");
        newGame.setStyle(buttonStyle);
        newGame.setOnAction(e -> restartApplication());
        javafx.scene.layout.HBox buttons = new javafx.scene.layout.HBox(8, evalButton, topMovesButton, newGame);

        Label topHeader = new Label("Top moves (Stockfish)");
        topHeader.setStyle("-fx-text-fill: white; -fx-font-size: 14px; -fx-font-weight: bold;");
        topMovesBox.getChildren().add(topHeader);
        for (int i = 0; i < 4; i++) {
            topMoveLabels[i] = new Label("…");
            topMoveLabels[i].setWrapText(true);
            topMoveLabels[i].setMaxWidth(Double.MAX_VALUE);
            topMoveLabels[i].setStyle("-fx-text-fill: #e8e8e8; -fx-font-size: 14px; -fx-font-family: monospace;"
                    + "-fx-background-color: #3a3734; -fx-background-radius: 4; -fx-padding: 8;");
            topMovesBox.getChildren().add(topMoveLabels[i]);
        }
        topMovesBox.setVisible(false);
        topMovesBox.setManaged(false);

        for (Label clock : new Label[]{whiteClock, blackClock}) {
            clock.setMaxWidth(Double.MAX_VALUE);
            clock.setVisible(settings.minutes() > 0);
            clock.setManaged(settings.minutes() > 0);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        // The clock of the player at the top of the board goes at the top
        Label topClock = flipped ? whiteClock : blackClock;
        Label bottomClock = flipped ? blackClock : whiteClock;
        sidePanel.getChildren().addAll(topClock, title, statusLabel, buttons, topMovesBox, spacer, bottomClock);
    }

    private void updateStatus() {
        if (gameOver) return;
        String text;
        if (settings.vsBot()) {
            text = isBotTurn() ? "Bot is thinking…" : "Your move (" + (settings.playerColor() == 'w' ? "white" : "black") + ")";
        } else {
            text = isWhiteTurn ? "White to move" : "Black to move";
        }
        if (isKingInCheck(isWhiteTurn ? 'w' : 'b')) {
            text += " — Check!";
        }
        statusLabel.setText(text);
    }

    // ===================== Timer =====================

    private void tickClock() {
        long now = System.nanoTime();
        if (!clockStarted || gameOver) {
            lastTick = now;
            return;
        }
        long elapsedMillis = (now - lastTick) / 1_000_000;
        lastTick += elapsedMillis * 1_000_000; // keep the leftover fraction for the next tick
        if (isWhiteTurn) whiteMillis -= elapsedMillis;
        else blackMillis -= elapsedMillis;

        if (whiteMillis <= 0 || blackMillis <= 0) {
            boolean whiteFlagged = whiteMillis <= 0;
            whiteMillis = Math.max(0, whiteMillis);
            blackMillis = Math.max(0, blackMillis);
            endGame();
            // Dialogs can't be shown from inside an animation, so show it just after
            Platform.runLater(() -> showResult("Time out", (whiteFlagged ? "Black" : "White") + " wins on time!"));
        }
        updateClocks();
    }

    private void updateClocks() {
        boolean youAreWhite = settings.playerColor() == 'w';
        String whiteName = settings.vsBot() ? (youAreWhite ? "You" : "Bot") : "White";
        String blackName = settings.vsBot() ? (youAreWhite ? "Bot" : "You") : "Black";
        whiteClock.setText(whiteName + "   " + formatTime(whiteMillis));
        blackClock.setText(blackName + "   " + formatTime(blackMillis));
        boolean running = clockStarted && !gameOver;
        styleClock(whiteClock, running && isWhiteTurn, whiteMillis);
        styleClock(blackClock, running && !isWhiteTurn, blackMillis);
    }

    private void styleClock(Label clock, boolean active, long millis) {
        String background = active ? (millis < 10_000 ? "#c33a3a" : "#ffffff") : "#3a3734";
        String text = active && millis >= 10_000 ? "#262421" : "#ffffff";
        clock.setStyle("-fx-font-size: 30px; -fx-font-family: monospace; -fx-font-weight: bold; -fx-padding: 8 16;"
                + "-fx-background-radius: 6; -fx-background-color: " + background + "; -fx-text-fill: " + text + ";");
    }

    private static String formatTime(long millis) {
        millis = Math.max(0, millis);
        long minutes = millis / 60_000;
        long seconds = (millis / 1000) % 60;
        if (millis < 10_000) {
            return String.format("%d:%02d.%d", minutes, seconds, (millis / 100) % 10);
        }
        return String.format("%d:%02d", minutes, seconds);
    }

    // ===================== Bot =====================

    private void configureBot() {
        int cores = Runtime.getRuntime().availableProcessors();
        switch (settings.difficulty()) {
            case "Easy" -> botEngine.setOption("Skill Level", 0);
            case "Medium" -> botEngine.setOption("Skill Level", 5);
            case "Hard" -> botEngine.setOption("Skill Level", 12);
            default -> { // Extreme: Stockfish at full strength
                botEngine.setOption("Skill Level", 20);
                botEngine.setOption("Threads", Math.max(1, cores / 2));
                botEngine.setOption("Hash", 512);
            }
        }
        botEngine.send("ucinewgame");
    }

    private String botGoCommand() {
        long thinkMillis;
        String depth;
        switch (settings.difficulty()) {
            case "Easy" -> { thinkMillis = 300; depth = " depth 1"; }
            case "Medium" -> { thinkMillis = 500; depth = " depth 6"; }
            case "Hard" -> { thinkMillis = 1000; depth = " depth 12"; }
            default -> { thinkMillis = 3000; depth = ""; }
        }
        if (settings.minutes() > 0) {
            // Don't let the bot run out of time
            long botMillis = settings.playerColor() == 'w' ? blackMillis : whiteMillis;
            long budget = botMillis / 30 + settings.incrementSeconds() * 800L;
            thinkMillis = Math.max(50, Math.min(thinkMillis, budget));
        }
        return "go movetime " + thinkMillis + depth;
    }

    private void requestBotMove() {
        if (botEngine == null || gameOver) return;
        String fen = currentFen();
        long requestedAt = System.currentTimeMillis();
        botEngine.setListener(line -> {
            if (!line.startsWith("bestmove")) return;
            String move = line.split("\\s+")[1];
            // Wait at least half a second so the bot's moves don't appear instantly
            long wait = Math.max(1, 500 - (System.currentTimeMillis() - requestedAt));
            Platform.runLater(() -> {
                PauseTransition pause = new PauseTransition(Duration.millis(wait));
                pause.setOnFinished(e -> Platform.runLater(() -> playEngineMove(move, fen)));
                pause.play();
            });
        });
        botEngine.send("position fen " + fen);
        botEngine.send(botGoCommand());
    }

    private void playEngineMove(String uci, String fenWhenAsked) {
        if (gameOver || uci.length() < 4 || !fenWhenAsked.equals(currentFen())) return;
        int fromCol = uci.charAt(0) - 'a', fromRow = 8 - (uci.charAt(1) - '0');
        int toCol = uci.charAt(2) - 'a', toRow = 8 - (uci.charAt(3) - '0');
        ChessPiece piece = chessboard[fromRow][fromCol];
        if (piece == null || !isValidMove(piece, toRow, toCol)) {
            System.out.println("Bot suggested a move this board doesn't allow: " + uci);
            return;
        }
        String promotion = uci.length() > 4 ? String.valueOf(uci.charAt(4)) : null;
        applyMove(piece, fromRow, fromCol, toRow, toCol, promotion);
    }

    /** The position in FEN, the format Stockfish reads. */
    private String currentFen() {
        StringBuilder fen = new StringBuilder();
        for (int row = 0; row < 8; row++) {
            int empty = 0;
            for (int col = 0; col < 8; col++) {
                ChessPiece piece = chessboard[row][col];
                if (piece == null) {
                    empty++;
                    continue;
                }
                if (empty > 0) fen.append(empty);
                empty = 0;
                char letter = piece.getType().charAt(1);
                fen.append(piece.getType().charAt(0) == 'w' ? Character.toUpperCase(letter) : letter);
            }
            if (empty > 0) fen.append(empty);
            if (row < 7) fen.append('/');
        }
        String castling = (castleWhiteKingSide ? "K" : "") + (castleWhiteQueenSide ? "Q" : "")
                + (castleBlackKingSide ? "k" : "") + (castleBlackQueenSide ? "q" : "");
        String enPassant = enPassantSquare == null ? "-"
                : "" + (char) ('a' + enPassantSquare[1]) + (8 - enPassantSquare[0]);
        fen.append(isWhiteTurn ? " w " : " b ").append(castling.isEmpty() ? "-" : castling)
                .append(' ').append(enPassant).append(" 0 ").append(fullMoveNumber);
        return fen.toString();
    }

    // ===================== Eval bar and top moves =====================

    private void buildEvalBar() {
        evalBar.setPrefWidth(36);
        evalBar.setMinWidth(36);
        evalBar.setMaxWidth(36);
        evalBar.setStyle("-fx-background-color: #403d39; -fx-background-radius: 4;");
        Region whitePart = new Region();
        whitePart.setStyle("-fx-background-color: #f0f0f0; -fx-background-radius: " + (flipped ? "4 4 0 0" : "0 0 4 4") + ";");
        whitePart.setMinHeight(0);
        whitePart.maxHeightProperty().bind(evalBar.heightProperty().multiply(whiteShare));
        StackPane.setAlignment(whitePart, flipped ? Pos.TOP_CENTER : Pos.BOTTOM_CENTER);
        evalLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 4 0;");
        evalBar.getChildren().addAll(whitePart, evalLabel);
        evalBar.setVisible(false);
    }

    private void analysisToggled() {
        boolean showEval = evalButton.isSelected();
        boolean showTop = topMovesButton.isSelected();
        evalBar.setVisible(showEval);
        topMovesBox.setVisible(showTop);
        topMovesBox.setManaged(showTop);

        if (!showEval && !showTop) {
            stopAnalysis();
            return;
        }
        if (analysisEngine == null) {
            try {
                analysisEngine = new Engine();
            } catch (java.io.IOException e) {
                statusLabel.setText(e.getMessage());
                return;
            }
            // Full strength: half the CPU cores, a big hash table, and the 4 best lines
            analysisEngine.setOption("Threads", Math.max(1, Runtime.getRuntime().availableProcessors() / 2));
            analysisEngine.setOption("Hash", 512);
            analysisEngine.setOption("MultiPV", 4);
            analysisEngine.setListener(this::onAnalysisLine);
            analysisTimeline = new Timeline(new KeyFrame(Duration.millis(200), e -> refreshAnalysisView()));
            analysisTimeline.setCycleCount(Timeline.INDEFINITE);
            analysisTimeline.play();
        }
        if (!analysing) {
            updateAnalysis();
        }
    }

    private void stopAnalysis() {
        if (analysisEngine != null && analysing) {
            pendingStops.incrementAndGet();
            analysisEngine.send("stop");
        }
        analysing = false;
    }

    /** Starts analysing the current position (after stopping the previous search). */
    private void updateAnalysis() {
        if (analysisEngine == null || !(evalButton.isSelected() || topMovesButton.isSelected())) return;
        stopAnalysis();
        synchronized (analysisLines) {
            java.util.Arrays.fill(analysisScores, null);
            java.util.Arrays.fill(analysisLines, null);
            analysisDepth = 0;
        }
        analysisFen = currentFen();
        analysisEngine.send("position fen " + analysisFen);
        analysisEngine.send("go infinite");
        analysing = true;
    }

    /** Reads one line from the analysis engine (on the engine's thread). */
    private void onAnalysisLine(String line) {
        if (line.startsWith("bestmove")) {
            // The search we stopped has finished; lines after this belong to the new position
            pendingStops.updateAndGet(n -> Math.max(0, n - 1));
            return;
        }
        if (pendingStops.get() > 0 || !line.startsWith("info") || !line.contains(" pv ")
                || line.contains("lowerbound") || line.contains("upperbound")) {
            return;
        }
        String fen = analysisFen;
        if (fen == null) return;

        String[] tokens = line.split("\\s+");
        int depth = 0, multipv = 1;
        Integer cp = null, mate = null;
        List<String> pv = new ArrayList<>();
        for (int i = 0; i < tokens.length; i++) {
            switch (tokens[i]) {
                case "depth" -> depth = Integer.parseInt(tokens[++i]);
                case "multipv" -> multipv = Integer.parseInt(tokens[++i]);
                case "cp" -> cp = Integer.parseInt(tokens[++i]);
                case "mate" -> mate = Integer.parseInt(tokens[++i]);
                case "pv" -> {
                    pv.addAll(List.of(tokens).subList(i + 1, tokens.length));
                    i = tokens.length;
                }
                default -> { }
            }
        }
        if (multipv < 1 || multipv > 4 || (cp == null && mate == null)) return;

        // Stockfish scores from the side to move; the bar and the list show white's point of view
        boolean whiteToMove = fen.split(" ")[1].equals("w");
        int sign = whiteToMove ? 1 : -1;
        String score;
        double share;
        if (mate != null) {
            int m = mate * sign;
            if (mate == 0) {
                score = "#";
                share = whiteToMove ? 0 : 1;
            } else {
                score = m > 0 ? "M" + m : "-M" + (-m);
                share = m > 0 ? 1 : 0;
            }
        } else {
            int whiteCp = cp * sign;
            score = String.format("%+.2f", whiteCp / 100.0);
            share = 1 / (1 + Math.exp(-whiteCp / 250.0));
        }

        String text;
        try {
            text = Notation.lineToSan(fen, pv, 12);
        } catch (RuntimeException e) {
            return; // a line from a position we've already left
        }

        synchronized (analysisLines) {
            if (!fen.equals(analysisFen)) return;
            analysisScores[multipv - 1] = score;
            analysisWhiteShares[multipv - 1] = share;
            analysisLines[multipv - 1] = text;
            if (multipv == 1) analysisDepth = depth;
        }
    }

    /** Shows the latest analysis (runs on the UI thread a few times a second). */
    private void refreshAnalysisView() {
        synchronized (analysisLines) {
            for (int i = 0; i < 4; i++) {
                topMoveLabels[i].setText(analysisScores[i] == null ? "…" : String.format("%-6s %s", analysisScores[i], analysisLines[i]));
            }
            ((Label) topMovesBox.getChildren().get(0)).setText(
                    "Top moves (Stockfish" + (analysisDepth > 0 ? ", depth " + analysisDepth : "") + ")");
            if (analysisScores[0] != null) {
                double share = analysisWhiteShares[0];
                if (Math.abs(share - whiteShare.get()) > 0.002) {
                    new Timeline(new KeyFrame(Duration.millis(300),
                            new javafx.animation.KeyValue(whiteShare, share))).play();
                }
                String score = analysisScores[0];
                boolean whiteBetter = share >= 0.5;
                evalLabel.setText(score.startsWith("+") ? score.substring(1, Math.min(score.length(), 5)) : score.replace("-", ""));
                evalLabel.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 4 0; -fx-text-fill: "
                        + (whiteBetter ? "#262421" : "#f0f0f0") + ";");
                StackPane.setAlignment(evalLabel, whiteBetter != flipped ? Pos.BOTTOM_CENTER : Pos.TOP_CENTER);
            }
        }
    }
}
