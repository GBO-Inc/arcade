package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A stored match with its players and every move, for one of its players. Players are ordered by
 * seat (seat 0 moved first) and moves by number. {@code move} is the game's own move shape.
 */
public record MatchRecordResponse(
    UUID matchId,
    GameType game,
    MatchStatus status,
    MatchEndReason result,
    Instant startedAt,
    Instant finishedAt,
    List<Player> players,
    List<Move> moves) {

  public record Player(long userId, String displayName, int seat, PlayerOutcome outcome) {}

  public record Move(int number, long playerId, JsonNode move, Instant playedAt) {}
}
