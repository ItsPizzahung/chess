package com.example.chess;

import java.util.List;

/**
 * Turns a line of engine moves (UCI, like "e2e4 e7e5") into standard algebraic notation (like "e4 e5"),
 * the way chess.com shows its top lines. Row 0 is rank 8; white pieces are upper case.
 */
public class Notation {
    private final char[][] board = new char[8][8];
    private boolean whiteToMove;
    private int fullMove;
    private int[] enPassant; // square a pawn can capture onto by en passant, or null

    private Notation(String fen) {
        String[] parts = fen.split(" ");
        String[] ranks = parts[0].split("/");
        for (int r = 0; r < 8; r++) {
            int c = 0;
            for (char ch : ranks[r].toCharArray()) {
                if (Character.isDigit(ch)) {
                    for (int i = 0; i < ch - '0'; i++) board[r][c++] = '.';
                } else {
                    board[r][c++] = ch;
                }
            }
        }
        whiteToMove = parts[1].equals("w");
        enPassant = parts.length > 3 && !parts[3].equals("-") ? square(parts[3]) : null;
        fullMove = parts.length > 5 ? Integer.parseInt(parts[5]) : 1;
    }

    /** Returns the line as text with move numbers, e.g. "1. e4 e5 2. Nf3" or "3... Nc6 4. Bb5". */
    public static String lineToSan(String fen, List<String> uciMoves, int maxMoves) {
        Notation n = new Notation(fen);
        StringBuilder out = new StringBuilder();
        int count = 0;
        for (String uci : uciMoves) {
            if (count++ >= maxMoves) break;
            if (n.whiteToMove) {
                out.append(n.fullMove).append(". ");
            } else if (out.length() == 0) {
                out.append(n.fullMove).append("... ");
            }
            String san = n.toSan(uci);
            if (san == null) break; // not a move we understand; stop here
            out.append(san).append(' ');
            n.play(uci);
        }
        return out.toString().trim();
    }

    private static int[] square(String s) {
        return new int[]{8 - (s.charAt(1) - '0'), s.charAt(0) - 'a'};
    }

    private static String name(int r, int c) {
        return "" + (char) ('a' + c) + (8 - r);
    }

    private static boolean isWhite(char p) {
        return Character.isUpperCase(p);
    }

    private String toSan(String uci) {
        if (uci.length() < 4) return null;
        int[] from = square(uci.substring(0, 2));
        int[] to = square(uci.substring(2, 4));
        char piece = board[from[0]][from[1]];
        if (piece == '.') return null;
        char type = Character.toUpperCase(piece);
        boolean capture = board[to[0]][to[1]] != '.';
        String san;

        if (type == 'K' && Math.abs(to[1] - from[1]) == 2) {
            san = to[1] > from[1] ? "O-O" : "O-O-O";
        } else if (type == 'P') {
            boolean enPassantCapture = from[1] != to[1] && !capture;
            san = (capture || enPassantCapture) ? (char) ('a' + from[1]) + "x" + name(to[0], to[1]) : name(to[0], to[1]);
            if (uci.length() > 4) san += "=" + Character.toUpperCase(uci.charAt(4));
        } else {
            // Add the file or rank when another piece of the same kind could also go to this square
            boolean other = false, sameFile = false, sameRank = false;
            for (int r = 0; r < 8; r++) {
                for (int c = 0; c < 8; c++) {
                    if ((r != from[0] || c != from[1]) && board[r][c] == piece && canReach(r, c, to[0], to[1])
                            && !leavesKingInCheck(r, c, to[0], to[1])) {
                        other = true;
                        if (c == from[1]) sameFile = true;
                        if (r == from[0]) sameRank = true;
                    }
                }
            }
            String disambiguation = "";
            if (other) {
                if (!sameFile) disambiguation = "" + (char) ('a' + from[1]);
                else if (!sameRank) disambiguation = "" + (8 - from[0]);
                else disambiguation = name(from[0], from[1]);
            }
            san = type + disambiguation + (capture ? "x" : "") + name(to[0], to[1]);
        }

        // Check (+) or checkmate (#)
        Notation after = copy();
        after.play(uci);
        if (after.inCheck(after.whiteToMove)) {
            san += after.hasLegalMove() ? "+" : "#";
        }
        return san;
    }

    private Notation copy() {
        Notation n = new Notation("8/8/8/8/8/8/8/8 w - - 0 1");
        for (int r = 0; r < 8; r++) n.board[r] = board[r].clone();
        n.whiteToMove = whiteToMove;
        n.fullMove = fullMove;
        n.enPassant = enPassant;
        return n;
    }

    private void play(String uci) {
        int[] from = square(uci.substring(0, 2));
        int[] to = square(uci.substring(2, 4));
        char piece = board[from[0]][from[1]];
        char type = Character.toUpperCase(piece);

        // En passant removes the pawn beside the moving pawn
        if (type == 'P' && from[1] != to[1] && board[to[0]][to[1]] == '.') {
            board[from[0]][to[1]] = '.';
        }
        // Castling also moves the rook
        if (type == 'K' && Math.abs(to[1] - from[1]) == 2) {
            int rookFrom = to[1] > from[1] ? 7 : 0;
            int rookTo = to[1] > from[1] ? 5 : 3;
            board[from[0]][rookTo] = board[from[0]][rookFrom];
            board[from[0]][rookFrom] = '.';
        }

        board[to[0]][to[1]] = piece;
        board[from[0]][from[1]] = '.';
        if (uci.length() > 4) {
            char promo = uci.charAt(4);
            board[to[0]][to[1]] = isWhite(piece) ? Character.toUpperCase(promo) : Character.toLowerCase(promo);
        }

        enPassant = (type == 'P' && Math.abs(to[0] - from[0]) == 2) ? new int[]{(from[0] + to[0]) / 2, from[1]} : null;
        if (!whiteToMove) fullMove++;
        whiteToMove = !whiteToMove;
    }

    /** Whether the piece on (r, c) could move to (tr, tc), ignoring whether its own king would be left in check. */
    private boolean canReach(int r, int c, int tr, int tc) {
        char piece = board[r][c];
        char target = board[tr][tc];
        if (piece == '.' || (r == tr && c == tc)) return false;
        if (target != '.' && isWhite(target) == isWhite(piece)) return false;
        int dr = tr - r, dc = tc - c;
        switch (Character.toUpperCase(piece)) {
            case 'P': {
                int dir = isWhite(piece) ? -1 : 1;
                int start = isWhite(piece) ? 6 : 1;
                if (dc == 0 && target == '.') {
                    if (dr == dir) return true;
                    return dr == 2 * dir && r == start && board[r + dir][c] == '.';
                }
                boolean epSquare = enPassant != null && enPassant[0] == tr && enPassant[1] == tc;
                return Math.abs(dc) == 1 && dr == dir && (target != '.' || epSquare);
            }
            case 'N':
                return (Math.abs(dr) == 2 && Math.abs(dc) == 1) || (Math.abs(dr) == 1 && Math.abs(dc) == 2);
            case 'K':
                return Math.abs(dr) <= 1 && Math.abs(dc) <= 1;
            case 'R':
                return (dr == 0 || dc == 0) && pathClear(r, c, tr, tc);
            case 'B':
                return Math.abs(dr) == Math.abs(dc) && pathClear(r, c, tr, tc);
            case 'Q':
                return (dr == 0 || dc == 0 || Math.abs(dr) == Math.abs(dc)) && pathClear(r, c, tr, tc);
            default:
                return false;
        }
    }

    private boolean pathClear(int r, int c, int tr, int tc) {
        int sr = Integer.compare(tr, r), sc = Integer.compare(tc, c);
        for (int cr = r + sr, cc = c + sc; cr != tr || cc != tc; cr += sr, cc += sc) {
            if (board[cr][cc] != '.') return false;
        }
        return true;
    }

    private boolean attacks(int r, int c, int tr, int tc) {
        char piece = board[r][c];
        if (Character.toUpperCase(piece) == 'P') {
            int dir = isWhite(piece) ? -1 : 1;
            return tr - r == dir && Math.abs(tc - c) == 1;
        }
        return canReach(r, c, tr, tc);
    }

    private boolean inCheck(boolean white) {
        char king = white ? 'K' : 'k';
        for (int kr = 0; kr < 8; kr++) {
            for (int kc = 0; kc < 8; kc++) {
                if (board[kr][kc] != king) continue;
                for (int r = 0; r < 8; r++) {
                    for (int c = 0; c < 8; c++) {
                        if (board[r][c] != '.' && isWhite(board[r][c]) != white && attacks(r, c, kr, kc)) return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean leavesKingInCheck(int r, int c, int tr, int tc) {
        Notation n = copy();
        boolean white = isWhite(board[r][c]);
        n.play(name(r, c) + name(tr, tc));
        return n.inCheck(white);
    }

    private boolean hasLegalMove() {
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == '.' || isWhite(board[r][c]) != whiteToMove) continue;
                for (int tr = 0; tr < 8; tr++) {
                    for (int tc = 0; tc < 8; tc++) {
                        if (canReach(r, c, tr, tc) && !leavesKingInCheck(r, c, tr, tc)) return true;
                    }
                }
            }
        }
        return false;
    }
}
