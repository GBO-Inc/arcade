package com.arcade.backend.engine.connectfour;

/** A board position; row 0 is the top row, row 5 the bottom one. */
public record ConnectFourCell(int row, int column) {}
