Chess using JavaFX


## Playing

Run `./mvnw javafx:run`. The start screen lets you pick:

- **Mode:** 1 player against a bot (as white, black or random; the board turns around when you play black) or 2 players on one screen
- **Bot difficulty:** Easy, Medium, Hard or Extreme (Stockfish at full strength)
- **Timer:** no timer, or a time control such as 3 | 2 (3 minutes plus 2 seconds per move)

During the game, **Eval bar** shows Stockfish's evaluation beside the board and **Top moves** shows its 4 best lines.

The bot, eval bar and top moves need [Stockfish](https://stockfishchess.org/download/). The game looks for it in your `PATH`,
then in `~/.local/bin/stockfish`; set `STOCKFISH_PATH` to use another location.
