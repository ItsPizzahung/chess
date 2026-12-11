package com.example.chess;

/**
 * The choices made on the start screen.
 *
 * @param vsBot            true for 1 player (you against the bot), false for 2 players
 * @param difficulty       Easy, Medium, Hard or Extreme (only used against the bot)
 * @param minutes          minutes on each clock, or 0 for no timer
 * @param incrementSeconds seconds added to a player's clock after each of their moves
 * @param playerColor      'w' or 'b': the colour you play against the bot (always 'w' for 2 players)
 */
public record GameSettings(boolean vsBot, String difficulty, int minutes, int incrementSeconds, char playerColor) {
}
