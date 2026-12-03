package com.arcade.backend.match;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Turns an ended live match into a {@link FinishedMatch} and stores it. A failed save is retried
 * once and then only logged, so a database problem never breaks the match for the players.
 */
@Component
public class MatchRecorder {

  private static final Logger log = LoggerFactory.getLogger(MatchRecorder.class);

  private final FinishedMatchStore store;
  private final ObjectMapper objectMapper;

  public MatchRecorder(FinishedMatchStore store, ObjectMapper objectMapper) {
    this.store = store;
    this.objectMapper = objectMapper;
  }

  public void record(Match<?, ?> match, MatchFinalResult result) {
    FinishedMatch finished;
    try {
      finished = toFinishedMatch(match, result);
    } catch (RuntimeException ex) {
      log.error("Could not convert match {} for saving", match.getId(), ex);
      return;
    }
    try {
      store.save(finished);
    } catch (RuntimeException first) {
      log.warn("Saving match {} failed, retrying once", match.getId(), first);
      try {
        store.save(finished);
      } catch (RuntimeException second) {
        log.error("Saving match {} failed again, it is not stored", match.getId(), second);
      }
    }
  }

  private FinishedMatch toFinishedMatch(Match<?, ?> match, MatchFinalResult result) {
    List<String> players = match.getPlayers();
    List<FinishedMatch.Player> seats =
        IntStream.range(0, players.size())
            .mapToObj(seat ->
                new FinishedMatch.Player(
                    players.get(seat), seat, outcomeFor(players.get(seat), result)))
            .toList();
    List<? extends PlayedMove<?>> played = match.getPlayedMoves();
    List<FinishedMatch.Move> moves =
        IntStream.range(0, played.size())
            .mapToObj(i ->
                new FinishedMatch.Move(
                    i + 1,
                    played.get(i).playerId(),
                    objectMapper.valueToTree(played.get(i).move()),
                    played.get(i).playedAt()))
            .toList();
    return new FinishedMatch(
        match.getId(),
        match.getGameType(),
        match.getStatus(),
        endReason(result.outcome()),
        match.getStartedAt(),
        match.getFinishedAt(),
        seats,
        moves);
  }

  private static MatchEndReason endReason(MatchFinalResult.Outcome outcome) {
    return switch (outcome) {
      case WIN -> MatchEndReason.WIN;
      case DRAW -> MatchEndReason.DRAW;
      case ABANDONED -> MatchEndReason.ABANDONED;
    };
  }

  private static PlayerOutcome outcomeFor(String playerId, MatchFinalResult result) {
    return switch (result.outcome()) {
      case WIN -> playerId.equals(result.winnerId()) ? PlayerOutcome.WIN : PlayerOutcome.LOSS;
      case DRAW -> PlayerOutcome.DRAW;
      case ABANDONED -> PlayerOutcome.ABANDONED;
    };
  }
}
