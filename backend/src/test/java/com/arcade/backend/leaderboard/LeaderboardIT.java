package com.arcade.backend.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.arcade.backend.AbstractIntegrationTest;
import com.arcade.backend.auth.LoginRequest;
import com.arcade.backend.auth.RegisterRequest;
import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.lobby.GameType;
import com.arcade.backend.match.FinishedMatch;
import com.arcade.backend.match.FinishedMatchStore;
import com.arcade.backend.match.Match;
import com.arcade.backend.match.MatchEndReason;
import com.arcade.backend.match.MatchService;
import com.arcade.backend.match.MatchStatus;
import com.arcade.backend.match.PlayerOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
class LeaderboardIT extends AbstractIntegrationTest {

  private static final String PASSWORD = "correct horse";
  private static final AtomicLong ROOM_IDS = new AtomicLong(1_000);

  @Autowired private MockMvc mockMvc;
  @Autowired private MatchService matchService;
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
  void finishingAMatchBumpsTheWinnersWinsAndTheLosersLossesOnce() throws Exception {
    Player first = signUp("Alice");
    Player second = signUp("Bob");

    Match<?, ?> match = playWin(first, second);

    String winnerId = match.getPlayers().get(0);
    assertThat(stats.find(GameType.TIC_TAC_TOE, Long.parseLong(winnerId)))
        .hasValueSatisfying(entry -> {
          assertThat(entry.wins()).isEqualTo(1);
          assertThat(entry.losses()).isZero();
          assertThat(entry.gamesPlayed()).isEqualTo(1);
        });
    String loserId = match.getPlayers().get(1);
    assertThat(stats.find(GameType.TIC_TAC_TOE, Long.parseLong(loserId)))
        .hasValueSatisfying(entry -> {
          assertThat(entry.wins()).isZero();
          assertThat(entry.losses()).isEqualTo(1);
          assertThat(entry.gamesPlayed()).isEqualTo(1);
        });
  }

  @Test
  void savingTheSameFinishedMatchAgainDoesNotCountItTwice() throws Exception {
    Player first = signUp("Alice");
    Player second = signUp("Bob");
    Match<?, ?> match = playWin(first, second);
    FinishedMatch saved = store.findById(match.getId()).orElseThrow();

    assertThatThrownBy(() -> store.save(saved)).isInstanceOf(RuntimeException.class);

    long winnerId = Long.parseLong(match.getPlayers().get(0));
    assertThat(stats.find(GameType.TIC_TAC_TOE, winnerId).orElseThrow().wins()).isEqualTo(1);
    assertThat(stats.find(GameType.TIC_TAC_TOE, winnerId).orElseThrow().gamesPlayed()).isEqualTo(1);
  }

  @Test
  void aDrawCountsForBothPlayers() throws Exception {
    Player first = signUp("Alice");
    Player second = signUp("Bob");
    Match<?, ?> match = playDraw(first, second);

    for (String id : match.getPlayers()) {
      assertThat(stats.find(GameType.TIC_TAC_TOE, Long.parseLong(id)))
          .hasValueSatisfying(entry -> {
            assertThat(entry.draws()).isEqualTo(1);
            assertThat(entry.wins()).isZero();
            assertThat(entry.losses()).isZero();
            assertThat(entry.gamesPlayed()).isEqualTo(1);
          });
    }
  }

  @Test
  void anAbandonedMatchChangesNoTotals() throws Exception {
    Player first = signUp("Alice");
    Player second = signUp("Bob");
    Instant now = Instant.now();

    store.save(
        new FinishedMatch(
            UUID.randomUUID(),
            GameType.TIC_TAC_TOE,
            MatchStatus.ABANDONED,
            MatchEndReason.ABANDONED,
            null,
            now,
            List.of(
                new FinishedMatch.Player(String.valueOf(first.id()), 0, PlayerOutcome.ABANDONED),
                new FinishedMatch.Player(String.valueOf(second.id()), 1, PlayerOutcome.ABANDONED)),
            List.of()));

    assertThat(stats.find(GameType.TIC_TAC_TOE, first.id())).isEmpty();
    assertThat(stats.find(GameType.TIC_TAC_TOE, second.id())).isEmpty();
  }

  @Test
  void leaderboardIsOrderedByWinsThenLossesThenNameAndPlayersWithoutGamesAreNotListed()
      throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    Player carol = signUp("Carol");
    signUp("Dave");
    // Alice beats Bob twice, Bob beats Carol, Carol and Alice draw.
    saveResult(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS);
    saveResult(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS);
    saveResult(bob, carol, PlayerOutcome.WIN, PlayerOutcome.LOSS);
    saveResult(carol, alice, PlayerOutcome.DRAW, PlayerOutcome.DRAW);

    leaderboard(alice.token(), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.game").value("TIC_TAC_TOE"))
        .andExpect(jsonPath("$.entries.length()").value(3))
        .andExpect(jsonPath("$.entries[0].rank").value(1))
        .andExpect(jsonPath("$.entries[0].displayName").value("Alice"))
        .andExpect(jsonPath("$.entries[0].wins").value(2))
        .andExpect(jsonPath("$.entries[0].losses").value(0))
        .andExpect(jsonPath("$.entries[0].draws").value(1))
        .andExpect(jsonPath("$.entries[0].gamesPlayed").value(3))
        .andExpect(jsonPath("$.entries[1].rank").value(2))
        .andExpect(jsonPath("$.entries[1].displayName").value("Bob"))
        .andExpect(jsonPath("$.entries[2].rank").value(3))
        .andExpect(jsonPath("$.entries[2].displayName").value("Carol"))
        .andExpect(jsonPath("$.me.rank").value(1))
        .andExpect(jsonPath("$.me.displayName").value("Alice"));
  }

  @Test
  void callerOutsideTheTopListStillGetsTheirOwnRank() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    saveResult(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS);

    leaderboard(bob.token(), "?limit=1")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.entries.length()").value(1))
        .andExpect(jsonPath("$.entries[0].displayName").value("Alice"))
        .andExpect(jsonPath("$.me.rank").value(2))
        .andExpect(jsonPath("$.me.displayName").value("Bob"))
        .andExpect(jsonPath("$.me.losses").value(1));
  }

  @Test
  void callerWithoutGamesGetsNullMeAndAnEmptyBoardIsEmpty() throws Exception {
    Player alice = signUp("Alice");

    leaderboard(alice.token(), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.entries.length()").value(0))
        .andExpect(jsonPath("$.me").value(org.hamcrest.Matchers.nullValue()));
  }

  @Test
  void invalidLimitOrGameIsRejectedAndAnonymousCallsAreUnauthorized() throws Exception {
    Player alice = signUp("Alice");

    leaderboard(alice.token(), "?limit=0").andExpect(status().isBadRequest());
    leaderboard(alice.token(), "?limit=101").andExpect(status().isBadRequest());
    leaderboard(alice.token(), "?limit=abc").andExpect(status().isBadRequest());
    leaderboard(alice.token(), "?game=CHESS").andExpect(status().isBadRequest());
    leaderboard(alice.token(), "?game=CONNECT_FOUR&limit=100").andExpect(status().isOk());
    mockMvc.perform(get("/api/leaderboard")).andExpect(status().isUnauthorized());
  }

  private ResultActions leaderboard(String token, String query) throws Exception {
    return mockMvc.perform(
        get("/api/leaderboard" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private void saveResult(Player first, Player second, PlayerOutcome one, PlayerOutcome two) {
    Instant now = Instant.now();
    MatchEndReason reason = one == PlayerOutcome.DRAW ? MatchEndReason.DRAW : MatchEndReason.WIN;
    store.save(
        new FinishedMatch(
            UUID.randomUUID(),
            GameType.TIC_TAC_TOE,
            MatchStatus.FINISHED,
            reason,
            now.minusSeconds(60),
            now,
            List.of(
                new FinishedMatch.Player(String.valueOf(first.id()), 0, one),
                new FinishedMatch.Player(String.valueOf(second.id()), 1, two)),
            List.of()));
  }

  private Match<?, ?> playWin(Player first, Player second) {
    Match<?, ?> match = startMatch(first, second);
    String x = match.getPlayers().get(0);
    String o = match.getPlayers().get(1);
    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 0));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 0));
    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 1));
    matchService.submitMove(match.getId(), o, new TicTacToeMove(1, 1));
    matchService.submitMove(match.getId(), x, new TicTacToeMove(0, 2));
    return match;
  }

  // X O X / X O O / O X X
  private Match<?, ?> playDraw(Player first, Player second) {
    Match<?, ?> match = startMatch(first, second);
    String x = match.getPlayers().get(0);
    String o = match.getPlayers().get(1);
    int[][] moves = {{0, 0}, {0, 1}, {0, 2}, {1, 1}, {1, 0}, {1, 2}, {2, 1}, {2, 0}, {2, 2}};
    for (int i = 0; i < moves.length; i++) {
      matchService.submitMove(
          match.getId(), i % 2 == 0 ? x : o, new TicTacToeMove(moves[i][0], moves[i][1]));
    }
    return match;
  }

  private Match<?, ?> startMatch(Player first, Player second) {
    Match<?, ?> match =
        matchService.createFromFullRoom(
            ROOM_IDS.incrementAndGet(),
            GameType.TIC_TAC_TOE,
            List.of(String.valueOf(first.id()), String.valueOf(second.id())));
    match.getPlayers().forEach(player -> matchService.connectPlayer(match.getId(), player));
    return match;
  }

  private Player signUp(String username) throws Exception {
    String registered =
        mockMvc
            .perform(
                post("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            new RegisterRequest(
                                username, username.toLowerCase() + "@example.com", PASSWORD))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String login =
        mockMvc
            .perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new LoginRequest(username, PASSWORD))))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return new Player(
        objectMapper.readTree(registered).get("id").asLong(),
        objectMapper.readTree(login).get("accessToken").asText());
  }

  private record Player(long id, String token) {}
}
