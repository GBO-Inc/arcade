package com.arcade.backend.engine.connectfour;

import com.arcade.backend.engine.GameEngine;
import com.arcade.backend.engine.MatchResult;
import com.arcade.backend.engine.MoveResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ConnectFourGameEngine
    implements GameEngine<ConnectFourState, ConnectFourMove, String> {

  public static final String GAME_ID = "connect-four";
  static final int ROWS = 6;
  static final int COLUMNS = 7;
  private static final int LINE_LENGTH = 4;
  private static final String MARK_RED = "R";
  private static final String MARK_YELLOW = "Y";

  /** Row and column steps for horizontal, vertical, falling and rising lines. */
  private static final int[][] DIRECTIONS = {{0, 1}, {1, 0}, {1, 1}, {-1, 1}};

  public String gameId() {
    return GAME_ID;
  }

  @Override
  public ConnectFourState initialState(List<String> players) {
    if (players == null || players.size() != 2) {
      throw new IllegalArgumentException("Exactly 2 players are required");
    }
    List<List<String>> emptyBoard = new ArrayList<>(ROWS);
    for (int r = 0; r < ROWS; r++) {
      emptyBoard.add(Collections.unmodifiableList(Arrays.asList(new String[COLUMNS])));
    }
    return new ConnectFourState(
        Collections.unmodifiableList(emptyBoard),
        players.get(0),
        players.get(1),
        players.get(0),
        List.of());
  }

  @Override
  public List<ConnectFourMove> legalMoves(ConnectFourState state, String player) {
    if (result(state).status() != MatchResult.Status.ONGOING
        || !state.currentPlayer().equals(player)) {
      return List.of();
    }
    List<ConnectFourMove> moves = new ArrayList<>();
    for (int c = 0; c < COLUMNS; c++) {
      if (lowestFreeRow(state.board(), c) >= 0) {
        moves.add(new ConnectFourMove(c));
      }
    }
    return List.copyOf(moves);
  }

  @Override
  public MoveResult<ConnectFourState> applyMove(ConnectFourState state, ConnectFourMove move) {
    if (result(state).status() != MatchResult.Status.ONGOING) {
      return MoveResult.rejected("Match is already finished");
    }
    if (move == null) {
      return MoveResult.rejected("Move must not be null");
    }
    if (move.column() < 0 || move.column() >= COLUMNS) {
      return MoveResult.rejected("Column is outside the board");
    }
    int row = lowestFreeRow(state.board(), move.column());
    if (row < 0) {
      return MoveResult.rejected("Column is full");
    }

    boolean redToMove = state.currentPlayer().equals(state.redPlayer());
    String mark = redToMove ? MARK_RED : MARK_YELLOW;
    String nextPlayer = redToMove ? state.yellowPlayer() : state.redPlayer();

    List<List<String>> newBoard = new ArrayList<>(ROWS);
    for (int r = 0; r < ROWS; r++) {
      List<String> newRow = new ArrayList<>(state.board().get(r));
      if (r == row) {
        newRow.set(move.column(), mark);
      }
      newBoard.add(Collections.unmodifiableList(newRow));
    }

    return MoveResult.success(
        new ConnectFourState(
            Collections.unmodifiableList(newBoard),
            state.redPlayer(),
            state.yellowPlayer(),
            nextPlayer,
            findWinningLine(newBoard)));
  }

  @Override
  public MatchResult<String> result(ConnectFourState state) {
    List<ConnectFourCell> line = findWinningLine(state.board());
    if (!line.isEmpty()) {
      ConnectFourCell first = line.get(0);
      String mark = state.board().get(first.row()).get(first.column());
      return MatchResult.win(mark.equals(MARK_RED) ? state.redPlayer() : state.yellowPlayer());
    }
    for (int c = 0; c < COLUMNS; c++) {
      if (lowestFreeRow(state.board(), c) >= 0) {
        return MatchResult.ongoing();
      }
    }
    return MatchResult.draw();
  }

  /** Returns the row a disc dropped into the column lands on, or -1 if the column is full. */
  private static int lowestFreeRow(List<List<String>> board, int column) {
    for (int r = ROWS - 1; r >= 0; r--) {
      if (board.get(r).get(column) == null) {
        return r;
      }
    }
    return -1;
  }

  /** Scans every start cell and direction; returns the first four in a row, or an empty list. */
  private static List<ConnectFourCell> findWinningLine(List<List<String>> board) {
    for (int r = 0; r < ROWS; r++) {
      for (int c = 0; c < COLUMNS; c++) {
        String mark = board.get(r).get(c);
        if (mark == null) {
          continue;
        }
        for (int[] direction : DIRECTIONS) {
          List<ConnectFourCell> line = lineFrom(board, r, c, direction, mark);
          if (!line.isEmpty()) {
            return line;
          }
        }
      }
    }
    return List.of();
  }

  private static List<ConnectFourCell> lineFrom(
      List<List<String>> board, int row, int column, int[] direction, String mark) {
    List<ConnectFourCell> cells = new ArrayList<>(LINE_LENGTH);
    for (int i = 0; i < LINE_LENGTH; i++) {
      int r = row + i * direction[0];
      int c = column + i * direction[1];
      if (r < 0 || r >= ROWS || c >= COLUMNS || !mark.equals(board.get(r).get(c))) {
        return List.of();
      }
      cells.add(new ConnectFourCell(r, c));
    }
    return List.copyOf(cells);
  }
}
