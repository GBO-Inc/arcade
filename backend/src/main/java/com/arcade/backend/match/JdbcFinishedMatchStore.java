package com.arcade.backend.match;

import com.arcade.backend.leaderboard.PlayerStatsRepository;
import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores finished matches with plain SQL: three tables with composite keys and a JSONB payload are
 * simpler to write as statements than as JPA entities.
 */
@Repository
public class JdbcFinishedMatchStore implements FinishedMatchStore {

  private final JdbcClient jdbc;
  private final ObjectMapper objectMapper;
  private final PlayerStatsRepository playerStats;

  public JdbcFinishedMatchStore(
      JdbcClient jdbc, ObjectMapper objectMapper, PlayerStatsRepository playerStats) {
    this.jdbc = jdbc;
    this.objectMapper = objectMapper;
    this.playerStats = playerStats;
  }

  /**
   * Saves the match and adds it to the players' totals in one transaction. The match insert comes
   * first: saving the same match id again fails on the primary key, which rolls everything back, so
   * a match can never be counted twice.
   */
  @Override
  @Transactional
  public void save(FinishedMatch match) {
    jdbc.sql(
            """
            INSERT INTO matches (id, game, status, result, started_at, finished_at)
            VALUES (:id, :game, :status, :result, :startedAt, :finishedAt)
            """)
        .param("id", match.id())
        .param("game", match.game().name())
        .param("status", match.status().name())
        .param("result", match.result().name())
        .param("startedAt", toTimestamp(match.startedAt()))
        .param("finishedAt", toTimestamp(match.finishedAt()))
        .update();
    for (FinishedMatch.Player player : match.players()) {
      jdbc.sql(
              """
              INSERT INTO match_players (match_id, user_id, seat, outcome)
              VALUES (:matchId, :userId, :seat, :outcome)
              """)
          .param("matchId", match.id())
          .param("userId", Long.parseLong(player.userId()))
          .param("seat", player.seat())
          .param("outcome", player.outcome().name())
          .update();
    }
    for (FinishedMatch.Move move : match.moves()) {
      jdbc.sql(
              """
              INSERT INTO match_moves (match_id, move_number, player_id, payload, created_at)
              VALUES (:matchId, :number, :playerId, CAST(:payload AS JSONB), :createdAt)
              """)
          .param("matchId", match.id())
          .param("number", move.number())
          .param("playerId", Long.parseLong(move.playerId()))
          .param("payload", move.payload().toString())
          .param("createdAt", toTimestamp(move.createdAt()))
          .update();
    }
    playerStats.recordMatch(match);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<FinishedMatch> findById(UUID matchId) {
    return jdbc.sql("SELECT * FROM matches WHERE id = :id")
        .param("id", matchId)
        .query((rs, row) ->
            new FinishedMatch(
                matchId,
                GameType.valueOf(rs.getString("game")),
                MatchStatus.valueOf(rs.getString("status")),
                MatchEndReason.valueOf(rs.getString("result")),
                toInstant(rs, "started_at"),
                toInstant(rs, "finished_at"),
                findPlayers(matchId),
                findMoves(matchId)))
        .optional();
  }

  private List<FinishedMatch.Player> findPlayers(UUID matchId) {
    return jdbc.sql("SELECT * FROM match_players WHERE match_id = :id ORDER BY seat")
        .param("id", matchId)
        .query((rs, row) ->
            new FinishedMatch.Player(
                String.valueOf(rs.getLong("user_id")),
                rs.getInt("seat"),
                PlayerOutcome.valueOf(rs.getString("outcome"))))
        .list();
  }

  private List<FinishedMatch.Move> findMoves(UUID matchId) {
    return jdbc.sql(
            """
            SELECT move_number, player_id, payload::text AS payload, created_at
            FROM match_moves WHERE match_id = :id ORDER BY move_number
            """)
        .param("id", matchId)
        .query((rs, row) ->
            new FinishedMatch.Move(
                rs.getInt("move_number"),
                String.valueOf(rs.getLong("player_id")),
                readJson(rs.getString("payload")),
                toInstant(rs, "created_at")))
        .list();
  }

  private JsonNode readJson(String json) {
    try {
      return objectMapper.readTree(json);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("Stored move payload is not valid JSON", ex);
    }
  }

  private static OffsetDateTime toTimestamp(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }

  private static Instant toInstant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }
}
