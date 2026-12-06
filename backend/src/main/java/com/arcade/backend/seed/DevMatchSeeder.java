package com.arcade.backend.seed;

import com.arcade.backend.auth.UserRepository;
import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.lobby.GameType;
import com.arcade.backend.match.FinishedMatch;
import com.arcade.backend.match.FinishedMatchStore;
import com.arcade.backend.match.MatchEndReason;
import com.arcade.backend.match.MatchStatus;
import com.arcade.backend.match.PlayerOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Adds a few finished tic-tac-toe matches between alice and bob, so the leaderboard has something
 * to show. They are saved through {@link FinishedMatchStore}, the same path as real matches, which
 * also fills the player totals.
 *
 * <p>Same two guards as {@link DevUserSeeder}, and it runs after it. Each match has a fixed id and
 * is skipped when it is already stored, so running the seed again adds nothing.
 */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "arcade.seed.enabled", havingValue = "true")
@Order(DevMatchSeeder.ORDER)
public class DevMatchSeeder implements ApplicationRunner {

  static final int ORDER = DevUserSeeder.ORDER + 1;

  /** The seeded matches. Alice wins two, Bob wins one and one is a draw. */
  static final List<SeedMatch> SEED_MATCHES =
      List.of(
          new SeedMatch(
              UUID.fromString("00000000-0000-4000-8000-000000000001"),
              "alice",
              "bob",
              false,
              // Alice completes the top row.
              moves(0, 0, 1, 0, 0, 1, 1, 1, 0, 2)),
          new SeedMatch(
              UUID.fromString("00000000-0000-4000-8000-000000000002"),
              "bob",
              "alice",
              false,
              // Bob completes the main diagonal.
              moves(0, 0, 0, 1, 1, 1, 0, 2, 2, 2)),
          new SeedMatch(
              UUID.fromString("00000000-0000-4000-8000-000000000003"),
              "alice",
              "bob",
              true,
              // The board ends as X O X / X O O / O X X with no line.
              moves(0, 0, 0, 1, 0, 2, 1, 1, 1, 0, 1, 2, 2, 1, 2, 0, 2, 2)),
          new SeedMatch(
              UUID.fromString("00000000-0000-4000-8000-000000000004"),
              "alice",
              "bob",
              false,
              // Alice completes the first column.
              moves(0, 0, 0, 1, 1, 0, 1, 1, 2, 0)));

  private static final Logger log = LoggerFactory.getLogger(DevMatchSeeder.class);

  private static final Instant FIRST_MATCH_STARTED = Instant.parse("2026-11-20T18:00:00Z");
  private static final Duration MOVE_INTERVAL = Duration.ofSeconds(10);

  private final FinishedMatchStore store;
  private final UserRepository users;
  private final ObjectMapper objectMapper;

  public DevMatchSeeder(FinishedMatchStore store, UserRepository users, ObjectMapper objectMapper) {
    this.store = store;
    this.users = users;
    this.objectMapper = objectMapper;
  }

  @Override
  public void run(ApplicationArguments args) {
    int created = 0;
    for (int i = 0; i < SEED_MATCHES.size(); i++) {
      SeedMatch seed = SEED_MATCHES.get(i);
      if (store.findById(seed.id()).isEmpty()) {
        store.save(toFinishedMatch(seed, FIRST_MATCH_STARTED.plus(Duration.ofHours(i))));
        created++;
      }
    }
    log.info("Dev seed: created {} finished matches", created);
  }

  private FinishedMatch toFinishedMatch(SeedMatch seed, Instant startedAt) {
    String first = userId(seed.firstPlayer());
    String second = userId(seed.secondPlayer());
    List<FinishedMatch.Move> moves =
        IntStream.range(0, seed.moves().size())
            .mapToObj(i ->
                new FinishedMatch.Move(
                    i + 1,
                    i % 2 == 0 ? first : second,
                    objectMapper.valueToTree(seed.moves().get(i)),
                    startedAt.plus(MOVE_INTERVAL.multipliedBy(i + 1))))
            .toList();
    // The first player always wins a decisive match here: they made the last move.
    PlayerOutcome firstOutcome = seed.draw() ? PlayerOutcome.DRAW : PlayerOutcome.WIN;
    PlayerOutcome secondOutcome = seed.draw() ? PlayerOutcome.DRAW : PlayerOutcome.LOSS;
    return new FinishedMatch(
        seed.id(),
        GameType.TIC_TAC_TOE,
        MatchStatus.FINISHED,
        seed.draw() ? MatchEndReason.DRAW : MatchEndReason.WIN,
        startedAt,
        startedAt.plus(MOVE_INTERVAL.multipliedBy(seed.moves().size() + 1)),
        List.of(
            new FinishedMatch.Player(first, 0, firstOutcome),
            new FinishedMatch.Player(second, 1, secondOutcome)),
        moves);
  }

  private String userId(String username) {
    return String.valueOf(
        users
            .findByUsernameIgnoreCase(username)
            .orElseThrow(() -> new IllegalStateException("Demo user " + username + " is missing"))
            .getId());
  }

  // Row and column pairs, in play order.
  private static List<TicTacToeMove> moves(int... rowsAndCols) {
    return IntStream.range(0, rowsAndCols.length / 2)
        .mapToObj(i -> new TicTacToeMove(rowsAndCols[2 * i], rowsAndCols[2 * i + 1]))
        .toList();
  }

  /** The first player moves first; a decisive match is won by them, otherwise it is a draw. */
  record SeedMatch(
      UUID id, String firstPlayer, String secondPlayer, boolean draw, List<TicTacToeMove> moves) {}
}
