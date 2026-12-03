package com.arcade.backend.engine.connectfour;

import java.util.List;

/**
 * Six rows of seven cells, top row first. A cell holds {@code "R"}, {@code "Y"} or null. {@code
 * winningCells} holds the four cells of the winning line once the game is won, otherwise it is
 * empty.
 */
public record ConnectFourState(
    List<List<String>> board,
    String redPlayer,
    String yellowPlayer,
    String currentPlayer,
    List<ConnectFourCell> winningCells) {}
