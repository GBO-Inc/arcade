package com.arcade.backend.engine.connectfour;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.arcade.backend.engine.MatchResult;
import com.arcade.backend.engine.MoveResult;
import com.arcade.backend.match.GameEngineRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class ConnectFourGameEngineTest {

  private final ConnectFourGameEngine engine = new ConnectFourGameEngine();
  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void initialStateIsAnEmptySevenBySixBoardWithRedStarting() {
    ConnectFourState state = engine.initialState(List.of("Alice", "Bob"));

    assertThat(state.redPlayer()).isEqualTo("Alice");
    assertThat(state.yellowPlayer()).isEqualTo("Bob");
    assertThat(state.currentPlayer()).isEqualTo("Alice");
    assertThat(state.board()).hasSize(6);
    for (List<String> row : state.board()) {
      assertThat(row).hasSize(7).containsOnlyNulls();
    }
    assertThat(state.winningCells()).isEmpty();
    assertThat(engine.result(state)).isEqualTo(MatchResult.ongoing());
  }

  @Test
  void initialStateRejectsWrongNumberOfPlayers() {
    assertThatThrownBy(() -> engine.initialState(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> engine.initialState(List.of("Alice")))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> engine.initialState(List.of("Alice", "Bob", "Carol")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void discFallsToTheLowestFreeRow() {
    ConnectFourState state = play(start(), 3, 3);

    assertThat(state.board().get(5).get(3)).isEqualTo("R");
    assertThat(state.board().get(4).get(3)).isEqualTo("Y");
    assertThat(state.board().get(3).get(3)).isNull();
    assertThat(state.currentPlayer()).isEqualTo("Alice");
  }

  @Test
  void outOfRangeColumnIsRejectedWithAReason() {
    ConnectFourState state = start();

    assertRejected(state, new ConnectFourMove(-1), "Column is outside the board");
    assertRejected(state, new ConnectFourMove(7), "Column is outside the board");
    assertRejected(state, null, "Move must not be null");
  }

  @Test
  void fullColumnIsRejectedWithAReason() {
    ConnectFourState state = play(start(), 0, 0, 0, 0, 0, 0);

    assertRejected(state, new ConnectFourMove(0), "Column is full");
    assertThat(engine.legalMoves(state, "Alice"))
        .extracting(ConnectFourMove::column)
        .containsExactly(1, 2, 3, 4, 5, 6);
  }

  @Test
  void horizontalWinIsDetectedWithItsCells() {
    // Red plays 0-3 on the bottom row, yellow stacks on top of red's discs.
    ConnectFourState state = play(start(), 0, 0, 1, 1, 2, 2, 3);

    assertThat(engine.result(state)).isEqualTo(MatchResult.win("Alice"));
    assertThat(state.winningCells())
        .containsExactly(cell(5, 0), cell(5, 1), cell(5, 2), cell(5, 3));
  }

  @Test
  void verticalWinIsDetectedWithItsCells() {
    ConnectFourState state = play(start(), 4, 5, 4, 5, 4, 5, 4);

    assertThat(engine.result(state)).isEqualTo(MatchResult.win("Alice"));
    assertThat(state.winningCells())
        .containsExactlyInAnyOrder(cell(5, 4), cell(4, 4), cell(3, 4), cell(2, 4));
  }

  @Test
  void risingDiagonalWinIsDetected() {
    // Red builds 5,0 / 4,1 / 3,2 / 2,3.
    ConnectFourState state = play(start(), 0, 1, 1, 2, 2, 3, 2, 3, 3, 6, 3);

    assertThat(engine.result(state)).isEqualTo(MatchResult.win("Alice"));
    assertThat(state.winningCells())
        .containsExactlyInAnyOrder(cell(5, 0), cell(4, 1), cell(3, 2), cell(2, 3));
  }

  @Test
  void fallingDiagonalWinInTheLastColumnAndLastRowIsDetected() {
    // Red builds 2,3 / 3,4 / 4,5 / 5,6, finishing on the bottom-right corner.
    ConnectFourState state = play(start(), 4, 5, 5, 4, 3, 3, 4, 3, 3, 0, 6);

    assertThat(engine.result(state)).isEqualTo(MatchResult.win("Alice"));
    assertThat(state.winningCells())
        .containsExactlyInAnyOrder(cell(2, 3), cell(3, 4), cell(4, 5), cell(5, 6));
  }

  @Test
  void horizontalWinEndingInTheLastColumnAndLastRowIsDetectedForYellow() {
    ConnectFourState state = play(start(), 0, 3, 0, 4, 0, 5, 1, 6);

    assertThat(engine.result(state)).isEqualTo(MatchResult.win("Bob"));
    assertThat(state.winningCells())
        .containsExactly(cell(5, 3), cell(5, 4), cell(5, 5), cell(5, 6));
  }

  @Test
  void fullBoardWithoutFourInARowIsADraw() {
    // Columns are filled in pairs with a pattern that never lines up four of a colour.
    int[] columnOrder = {0, 1, 0, 1, 0, 1, 1, 0, 1, 0, 1, 0, 2, 3, 2, 3, 2, 3, 3, 2, 3, 2, 3, 2};
    ConnectFourState state = play(start(), columnOrder);
    state = play(state, 4, 5, 4, 5, 4, 5, 5, 4, 5, 4, 5, 4, 6, 6, 6, 6, 6, 6);

    assertThat(engine.result(state)).isEqualTo(MatchResult.draw());
    assertThat(state.winningCells()).isEmpty();
    assertThat(engine.legalMoves(state, state.currentPlayer())).isEmpty();
  }

  @Test
  void noMoveIsAcceptedAfterTheGameEnded() {
    ConnectFourState won = play(start(), 4, 5, 4, 5, 4, 5, 4);

    assertRejected(won, new ConnectFourMove(0), "Match is already finished");
    assertThat(engine.legalMoves(won, "Bob")).isEmpty();
  }

  @Test
  void legalMovesAreEmptyForThePlayerNotOnTurn() {
    assertThat(engine.legalMoves(start(), "Bob")).isEmpty();
    assertThat(engine.legalMoves(start(), "Alice")).hasSize(7);
  }

  @Test
  void stateAndMoveRoundTripThroughJson() throws Exception {
    ConnectFourState state = play(start(), 4, 5, 4, 5, 4, 5, 4);
    ConnectFourMove move = new ConnectFourMove(3);

    String stateJson = objectMapper.writeValueAsString(state);
    String moveJson = objectMapper.writeValueAsString(move);

    assertThat(objectMapper.readValue(stateJson, ConnectFourState.class)).isEqualTo(state);
    assertThat(moveJson).isEqualTo("{\"column\":3}");
    assertThat(objectMapper.readValue(moveJson, ConnectFourMove.class)).isEqualTo(move);
  }

  @Test
  void engineRegistersUnderConnectFourId() {
    GameEngineRegistry registry = new GameEngineRegistry();

    assertThat(registry.getById("connect-four")).isInstanceOf(ConnectFourGameEngine.class);
  }

  private ConnectFourState start() {
    return engine.initialState(List.of("Alice", "Bob"));
  }

  private ConnectFourState play(ConnectFourState state, int... columns) {
    for (int column : columns) {
      MoveResult<ConnectFourState> result = engine.applyMove(state, new ConnectFourMove(column));
      assertThat(result.successful()).as("move in column %d", column).isTrue();
      state = result.newState();
    }
    return state;
  }

  private void assertRejected(ConnectFourState state, ConnectFourMove move, String reason) {
    MoveResult<ConnectFourState> result = engine.applyMove(state, move);
    assertThat(result.successful()).isFalse();
    assertThat(result.rejectionReason()).isEqualTo(reason);
  }

  private static ConnectFourCell cell(int row, int column) {
    return new ConnectFourCell(row, column);
  }
}
