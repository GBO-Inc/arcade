package com.arcade.backend.match;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.arcade.backend.AbstractIntegrationTest;
import com.arcade.backend.auth.LoginRequest;
import com.arcade.backend.auth.RegisterRequest;
import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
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
class MatchHistoryApiIT extends AbstractIntegrationTest {

  private static final String PASSWORD = "correct horse";
  private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

  @Autowired private MockMvc mockMvc;
  @Autowired private FinishedMatchStore store;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private ObjectMapper objectMapper;

  @BeforeEach
  @AfterEach
  void clean() {
    jdbcTemplate.update("delete from player_stats");
    jdbcTemplate.update("delete from matches");
    jdbcTemplate.update("delete from users");
  }

  @Test
  void listShowsTheCallersMatchesNewestFirstWithOpponentOutcomeDateAndMoveCount() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    Player carol = signUp("Carol");
    UUID older = save(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS, 1, 5);
    UUID newer = save(carol, alice, PlayerOutcome.DRAW, PlayerOutcome.DRAW, 2, 9);

    mine(alice.token(), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.page").value(0))
        .andExpect(jsonPath("$.size").value(20))
        .andExpect(jsonPath("$.totalItems").value(2))
        .andExpect(jsonPath("$.totalPages").value(1))
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].matchId").value(newer.toString()))
        .andExpect(jsonPath("$.items[0].game").value("TIC_TAC_TOE"))
        .andExpect(jsonPath("$.items[0].outcome").value("DRAW"))
        .andExpect(jsonPath("$.items[0].opponentId").value(carol.id()))
        .andExpect(jsonPath("$.items[0].opponentName").value("Carol"))
        .andExpect(jsonPath("$.items[0].finishedAt").value("2026-12-01T12:00:00Z"))
        .andExpect(jsonPath("$.items[0].moveCount").value(9))
        .andExpect(jsonPath("$.items[1].matchId").value(older.toString()))
        .andExpect(jsonPath("$.items[1].outcome").value("WIN"))
        .andExpect(jsonPath("$.items[1].opponentName").value("Bob"))
        .andExpect(jsonPath("$.items[1].moveCount").value(5));
  }

  @Test
  void aUserNeverSeesAnotherUsersMatchesInTheList() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    Player carol = signUp("Carol");
    Player dave = signUp("Dave");
    UUID aliceAndBob = save(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS, 1, 5);
    save(carol, dave, PlayerOutcome.WIN, PlayerOutcome.LOSS, 2, 5);
    save(dave, carol, PlayerOutcome.WIN, PlayerOutcome.LOSS, 3, 5);

    mine(alice.token(), "")
        .andExpect(jsonPath("$.totalItems").value(1))
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].matchId").value(aliceAndBob.toString()));
    mine(carol.token(), "")
        .andExpect(jsonPath("$.totalItems").value(2))
        .andExpect(jsonPath("$.items[*].opponentName", everyItem(is("Dave"))));
  }

  @Test
  void listCanBeFilteredByGameAndPaged() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    for (int hour = 1; hour <= 5; hour++) {
      save(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS, hour, 5);
    }
    UUID connectFour =
        save(GameType.CONNECT_FOUR, alice, bob, PlayerOutcome.LOSS, PlayerOutcome.WIN, 6, 7);

    mine(alice.token(), "?game=CONNECT_FOUR")
        .andExpect(jsonPath("$.totalItems").value(1))
        .andExpect(jsonPath("$.items[0].matchId").value(connectFour.toString()))
        .andExpect(jsonPath("$.items[0].outcome").value("LOSS"));
    mine(alice.token(), "?game=TIC_TAC_TOE&page=1&size=2")
        .andExpect(jsonPath("$.page").value(1))
        .andExpect(jsonPath("$.size").value(2))
        .andExpect(jsonPath("$.totalItems").value(5))
        .andExpect(jsonPath("$.totalPages").value(3))
        .andExpect(jsonPath("$.items.length()").value(2))
        .andExpect(jsonPath("$.items[0].finishedAt").value("2026-12-01T13:00:00Z"))
        .andExpect(jsonPath("$.items[1].finishedAt").value("2026-12-01T12:00:00Z"));
  }

  @Test
  void pageSizeIsCappedAtFiftyAndInvalidParametersAreRejected() throws Exception {
    Player alice = signUp("Alice");

    mine(alice.token(), "?size=500")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.size").value(50));
    mine(alice.token(), "?size=0").andExpect(status().isBadRequest());
    mine(alice.token(), "?page=-1").andExpect(status().isBadRequest());
    mine(alice.token(), "?game=CHESS").andExpect(status().isBadRequest());
    mockMvc.perform(get("/api/matches/mine")).andExpect(status().isUnauthorized());
  }

  @Test
  void emptyHistoryIsAnEmptyPage() throws Exception {
    Player alice = signUp("Alice");

    mine(alice.token(), "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(0))
        .andExpect(jsonPath("$.totalItems").value(0))
        .andExpect(jsonPath("$.totalPages").value(0));
  }

  @Test
  void recordReturnsTheFullMatchWithMovesToItsPlayers() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    UUID id = save(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS, 1, 3);

    record(bob.token(), id)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.matchId").value(id.toString()))
        .andExpect(jsonPath("$.game").value("TIC_TAC_TOE"))
        .andExpect(jsonPath("$.status").value("FINISHED"))
        .andExpect(jsonPath("$.result").value("WIN"))
        .andExpect(jsonPath("$.startedAt").value("2026-12-01T10:50:00Z"))
        .andExpect(jsonPath("$.finishedAt").value("2026-12-01T11:00:00Z"))
        .andExpect(jsonPath("$.players.length()").value(2))
        .andExpect(jsonPath("$.players[0].userId").value(alice.id()))
        .andExpect(jsonPath("$.players[0].displayName").value("Alice"))
        .andExpect(jsonPath("$.players[0].seat").value(0))
        .andExpect(jsonPath("$.players[0].outcome").value("WIN"))
        .andExpect(jsonPath("$.players[1].displayName").value("Bob"))
        .andExpect(jsonPath("$.players[1].outcome").value("LOSS"))
        .andExpect(jsonPath("$.moves.length()").value(3))
        .andExpect(jsonPath("$.moves[0].number").value(1))
        .andExpect(jsonPath("$.moves[0].playerId").value(alice.id()))
        .andExpect(jsonPath("$.moves[0].move.row").value(0))
        .andExpect(jsonPath("$.moves[1].playerId").value(bob.id()))
        .andExpect(jsonPath("$.moves[2].number").value(3));
  }

  @Test
  void recordIsForbiddenToOtherUsersAndUnknownMatchesAreNotFound() throws Exception {
    Player alice = signUp("Alice");
    Player bob = signUp("Bob");
    Player eve = signUp("Eve");
    UUID id = save(alice, bob, PlayerOutcome.WIN, PlayerOutcome.LOSS, 1, 3);

    record(eve.token(), id).andExpect(status().isForbidden());
    record(alice.token(), UUID.randomUUID()).andExpect(status().isNotFound());
    mockMvc.perform(get("/api/matches/" + id + "/record")).andExpect(status().isUnauthorized());
  }

  private ResultActions mine(String token, String query) throws Exception {
    return mockMvc.perform(
        get("/api/matches/mine" + query).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private ResultActions record(String token, UUID id) throws Exception {
    return mockMvc.perform(
        get("/api/matches/" + id + "/record").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private UUID save(
      Player first, Player second, PlayerOutcome one, PlayerOutcome two, int hour, int moves) {
    return save(GameType.TIC_TAC_TOE, first, second, one, two, hour, moves);
  }

  /** Saves a match that finished {@code hour} hours after {@link #BASE}, with dummy moves. */
  private UUID save(
      GameType game,
      Player first,
      Player second,
      PlayerOutcome one,
      PlayerOutcome two,
      int hour,
      int moveCount) {
    Instant finished = BASE.plus(hour, ChronoUnit.HOURS);
    Instant started = finished.minus(10, ChronoUnit.MINUTES);
    List<FinishedMatch.Move> moves =
        IntStream.rangeClosed(1, moveCount)
            .mapToObj(n ->
                new FinishedMatch.Move(
                    n,
                    String.valueOf(n % 2 == 1 ? first.id() : second.id()),
                    objectMapper.valueToTree(new TicTacToeMove((n - 1) / 3, (n - 1) % 3)),
                    started.plusSeconds(n)))
            .toList();
    UUID id = UUID.randomUUID();
    store.save(
        new FinishedMatch(
            id,
            game,
            MatchStatus.FINISHED,
            one == PlayerOutcome.DRAW ? MatchEndReason.DRAW : MatchEndReason.WIN,
            started,
            finished,
            List.of(
                new FinishedMatch.Player(String.valueOf(first.id()), 0, one),
                new FinishedMatch.Player(String.valueOf(second.id()), 1, two)),
            moves));
    return id;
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
