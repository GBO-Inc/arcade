package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A finished match as it is stored: players ordered by seat (seat 0 moved first) and moves ordered
 * by number, starting at 1. {@code startedAt} is null for a match abandoned before both players
 * connected.
 */
public record FinishedMatch(
    UUID id,
    GameType game,
    MatchStatus status,
    MatchEndReason result,
    Instant startedAt,
    Instant finishedAt,
    List<Player> players,
    List<Move> moves) {

  public record Player(String userId, int seat, PlayerOutcome outcome) {}

  public record Move(int number, String playerId, JsonNode payload, Instant createdAt) {}
}
