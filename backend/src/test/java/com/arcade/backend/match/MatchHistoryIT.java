package com.arcade.backend.match;

import static org.assertj.core.api.Assertions.assertThat;

import com.arcade.backend.AbstractIntegrationTest;
import com.arcade.backend.auth.User;
import com.arcade.backend.auth.UserRepository;
import com.arcade.backend.engine.tictactoe.TicTacToeGameEngine;
import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.engine.tictactoe.TicTacToeState;
import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class MatchHistoryIT extends AbstractIntegrationTest {

  @Autowired private MatchService matchService;
  @Autowired private FinishedMatchStore store;
  @Autowired private UserRepository userRepository;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void finishedTicTacToeMatchIsSavedAndItsMovesReplayToTheSameFinalState() throws Exception {
    String first = newUserId();
    String second = newUserId();
    Match<TicTacToeState, TicTacToeMove> match =
        matchService.createFromFullRoom(1L, GameType.TIC_TAC_TOE, List.of(first, second));
    String x = match.getPlayers().get(0);
    String o = match.getPlayers().get(1);
    matchService.connectPlayer(match.getId(), x);
    matchService.connectPlayer(match.getId(), o);

    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 0));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 0));
    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 1));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 1));
    MatchStateResponse last = matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 2));

    FinishedMatch saved = store.findById(match.getId()).orElseThrow();
    assertThat(saved.game()).isEqualTo(GameType.TIC_TAC_TOE);
    assertThat(saved.status()).isEqualTo(MatchStatus.FINISHED);
    assertThat(saved.result()).isEqualTo(MatchEndReason.WIN);
    assertThat(saved.startedAt()).isNotNull();
    assertThat(saved.finishedAt()).isAfterOrEqualTo(saved.startedAt());
    assertThat(saved.players())
        .containsExactly(
            new FinishedMatch.Player(x, 0, PlayerOutcome.WIN),
            new FinishedMatch.Player(o, 1, PlayerOutcome.LOSS));
    assertThat(saved.moves()).extracting(FinishedMatch.Move::number).containsExactly(1, 2, 3, 4, 5);
    assertThat(saved.moves())
        .extracting(FinishedMatch.Move::playerId)
        .containsExactly(x, o, x, o, x);

    TicTacToeGameEngine engine = new TicTacToeGameEngine();
    TicTacToeState replayed =
        engine.initialState(saved.players().stream().map(FinishedMatch.Player::userId).toList());
    for (FinishedMatch.Move move : saved.moves()) {
      TicTacToeMove parsed = objectMapper.treeToValue(move.payload(), TicTacToeMove.class);
      replayed = engine.applyMove(replayed, parsed).newState();
    }
    assertThat(replayed).isEqualTo(last.state());
  }

  @Test
  void matchEndedByResignationIsSavedAndReloaded() {
    String winner = newUserId();
    String resigner = newUserId();
    Instant started = Instant.now().truncatedTo(ChronoUnit.MICROS);
    FinishedMatch resigned =
        new FinishedMatch(
            UUID.randomUUID(),
            GameType.TIC_TAC_TOE,
            MatchStatus.FINISHED,
            MatchEndReason.RESIGNED,
            started,
            started.plusSeconds(20),
            List.of(
                new FinishedMatch.Player(resigner, 0, PlayerOutcome.LOSS),
                new FinishedMatch.Player(winner, 1, PlayerOutcome.WIN)),
            List.of(
                new FinishedMatch.Move(
                    1,
                    resigner,
                    objectMapper.valueToTree(new TicTacToeMove(1, 1)),
                    started.plusSeconds(5))));

    store.save(resigned);

    assertThat(store.findById(resigned.id())).contains(resigned);
  }

  @Test
  void aMatchThatCannotBeSavedStillFinishesForThePlayers() {
    // These ids belong to no user, so the foreign keys reject the insert on both attempts.
    Match<TicTacToeState, TicTacToeMove> match =
        matchService.createFromFullRoom(2L, GameType.TIC_TAC_TOE, List.of("-1", "-2"));
    String x = match.getPlayers().get(0);
    String o = match.getPlayers().get(1);
    matchService.connectPlayer(match.getId(), x);
    matchService.connectPlayer(match.getId(), o);

    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 0));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 0));
    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 1));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 1));
    MatchStateResponse last = matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 2));

    assertThat(last.status()).isEqualTo(MatchStatus.FINISHED);
    assertThat(store.findById(match.getId())).isEmpty();
  }

  @Test
  void historyTablesAreIndexedByUserAndFinishDate() {
    List<String> indexes =
        jdbcTemplate.queryForList(
            "SELECT indexname FROM pg_indexes WHERE tablename IN ('matches', 'match_players')",
            String.class);

    assertThat(indexes).contains("matches_finished_at_idx", "match_players_user_idx");
  }

  private String newUserId() {
    String name = "h" + UUID.randomUUID().toString().substring(0, 12);
    User user =
        userRepository.save(new User(name, name + "@example.com", "x", name, Instant.now()));
    return String.valueOf(user.getId());
  }
}
