package com.arcade.backend.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.arcade.backend.AbstractIntegrationTest;
import com.arcade.backend.engine.MatchResult;
import com.arcade.backend.engine.MoveResult;
import com.arcade.backend.engine.tictactoe.TicTacToeGameEngine;
import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.engine.tictactoe.TicTacToeState;
import com.arcade.backend.leaderboard.LeaderboardEntry;
import com.arcade.backend.leaderboard.PlayerStatsRepository;
import com.arcade.backend.lobby.GameType;
import com.arcade.backend.match.FinishedMatch;
import com.arcade.backend.match.FinishedMatchStore;
import com.arcade.backend.match.MatchEndReason;
import com.arcade.backend.match.PlayerOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@ActiveProfiles("dev")
@TestPropertySource(properties = "arcade.seed.enabled=true")
class DevMatchSeederIT extends AbstractIntegrationTest {

  @Autowired private DevUserSeeder userSeeder;
  @Autowired private DevMatchSeeder matchSeeder;
  @Autowired private FinishedMatchStore store;
  @Autowired private PlayerStatsRepository stats;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private ObjectMapper objectMapper;

  @BeforeEach
  @AfterEach
  void clean() {
    jdbcTemplate.update("delete from matches");
    jdbcTemplate.update("delete from users");
  }

  @Test
  void seedStoresFinishedMatchesWithAWinForEachPlayerAndADraw() {
    seed();

    List<FinishedMatch> matches = seededMatches();
    assertThat(matches).hasSize(DevMatchSeeder.SEED_MATCHES.size());
    assertThat(matches)
        .allSatisfy(match -> {
          assertThat(match.game()).isEqualTo(GameType.TIC_TAC_TOE);
          assertThat(match.players()).hasSize(2);
          assertThat(match.moves()).isNotEmpty();
        });
    assertThat(winnerNames(matches)).contains("alice", "bob");
    assertThat(matches).extracting(FinishedMatch::result).contains(MatchEndReason.DRAW);
  }

  @Test
  void seededMovesReplayThroughTheEngineToTheStoredResult() throws Exception {
    seed();
    TicTacToeGameEngine engine = new TicTacToeGameEngine();

    for (FinishedMatch match : seededMatches()) {
      TicTacToeState state =
          engine.initialState(match.players().stream().map(FinishedMatch.Player::userId).toList());
      for (FinishedMatch.Move move : match.moves()) {
        assertThat(engine.result(state).status()).isEqualTo(MatchResult.Status.ONGOING);
        assertThat(move.playerId()).isEqualTo(state.currentPlayer());
        MoveResult<TicTacToeState> applied =
            engine.applyMove(state, objectMapper.treeToValue(move.payload(), TicTacToeMove.class));
        assertThat(applied.successful()).isTrue();
        state = applied.newState();
      }
      MatchResult<String> result = engine.result(state);
      if (match.result() == MatchEndReason.DRAW) {
        assertThat(result.status()).isEqualTo(MatchResult.Status.DRAW);
        assertThat(match.players()).allMatch(p -> p.outcome() == PlayerOutcome.DRAW);
      } else {
        assertThat(result.status()).isEqualTo(MatchResult.Status.WIN);
        assertThat(match.players())
            .filteredOn(p -> p.outcome() == PlayerOutcome.WIN)
            .extracting(FinishedMatch.Player::userId)
            .containsExactly(result.winner());
      }
    }
  }

  @Test
  void seedFillsPlayerTotalsSoTheLeaderboardShowsThem() {
    seed();

    assertThat(stats.top(GameType.TIC_TAC_TOE, 10))
        .extracting(
            LeaderboardEntry::displayName,
            LeaderboardEntry::wins,
            LeaderboardEntry::losses,
            LeaderboardEntry::draws)
        .containsExactly(tuple("Alice", 2, 1, 1), tuple("Bob", 1, 2, 1));
  }

  @Test
  void runningTheSeedAgainAddsNoMatchesAndDoesNotCountThemTwice() {
    seed();
    seed();

    assertThat(jdbcTemplate.queryForObject("select count(*) from matches", Integer.class))
        .isEqualTo(DevMatchSeeder.SEED_MATCHES.size());
    assertThat(stats.top(GameType.TIC_TAC_TOE, 10))
        .extracting(LeaderboardEntry::gamesPlayed)
        .containsExactly(4, 4);
  }

  private void seed() {
    userSeeder.run(new DefaultApplicationArguments());
    matchSeeder.run(new DefaultApplicationArguments());
  }

  private List<FinishedMatch> seededMatches() {
    return DevMatchSeeder.SEED_MATCHES.stream()
        .map(seed -> store.findById(seed.id()).orElseThrow())
        .toList();
  }

  private List<String> winnerNames(List<FinishedMatch> matches) {
    return matches.stream()
        .flatMap(match -> match.players().stream())
        .filter(player -> player.outcome() == PlayerOutcome.WIN)
        .map(player ->
            jdbcTemplate.queryForObject(
                "select username from users where id = ?",
                String.class,
                Long.parseLong(player.userId())))
        .toList();
  }
}
