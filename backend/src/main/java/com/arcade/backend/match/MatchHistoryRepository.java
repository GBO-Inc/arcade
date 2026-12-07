package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Reads a player's stored matches with plain SQL, like {@link JdbcFinishedMatchStore}. */
@Repository
public class MatchHistoryRepository {

  // The game filter is appended only when present: a null parameter in "(:game IS NULL OR ...)"
  // has no type Postgres can infer.
  private static final String GAME_FILTER = " AND m.game = :game";

  private final JdbcClient jdbc;

  public MatchHistoryRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public long count(long userId, GameType game) {
    String sql =
        """
        SELECT COUNT(*)
        FROM match_players me
        JOIN matches m ON m.id = me.match_id
        WHERE me.user_id = :userId
        """
            + (game == null ? "" : GAME_FILTER);
    return withGame(jdbc.sql(sql).param("userId", userId), game).query(Long.class).single();
  }

  /** Newest first; the match id breaks ties so paging is stable. */
  @Transactional(readOnly = true)
  public List<MatchHistoryItem> find(long userId, GameType game, int limit, long offset) {
    String sql =
        """
        SELECT m.id, m.game, m.result, m.finished_at, me.outcome,
               opp.user_id AS opponent_id, u.display_name AS opponent_name,
               (SELECT COUNT(*) FROM match_moves mv WHERE mv.match_id = m.id) AS move_count
        FROM match_players me
        JOIN matches m ON m.id = me.match_id
        LEFT JOIN match_players opp ON opp.match_id = m.id AND opp.user_id <> me.user_id
        LEFT JOIN users u ON u.id = opp.user_id
        WHERE me.user_id = :userId
        """
            + (game == null ? "" : GAME_FILTER)
            + " ORDER BY m.finished_at DESC, m.id LIMIT :limit OFFSET :offset";
    JdbcClient.StatementSpec statement =
        jdbc.sql(sql).param("userId", userId).param("limit", limit).param("offset", offset);
    return withGame(statement, game)
        .query((rs, row) ->
            new MatchHistoryItem(
                rs.getObject("id", UUID.class),
                GameType.valueOf(rs.getString("game")),
                PlayerOutcome.valueOf(rs.getString("outcome")),
                MatchEndReason.valueOf(rs.getString("result")),
                rs.getObject("opponent_id", Long.class),
                rs.getString("opponent_name"),
                rs.getObject("finished_at", OffsetDateTime.class).toInstant(),
                rs.getInt("move_count")))
        .list();
  }

  @Transactional(readOnly = true)
  public Map<Long, String> displayNames(Collection<Long> userIds) {
    return jdbc
        .sql("SELECT id, display_name FROM users WHERE id IN (:ids)")
        .param("ids", userIds)
        .query((rs, row) -> Map.entry(rs.getLong("id"), rs.getString("display_name")))
        .list()
        .stream()
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  private static JdbcClient.StatementSpec withGame(
      JdbcClient.StatementSpec statement, GameType game) {
    return game == null ? statement : statement.param("game", game.name());
  }
}
