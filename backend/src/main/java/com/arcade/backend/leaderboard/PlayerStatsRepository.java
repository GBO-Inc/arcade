package com.arcade.backend.leaderboard;

import com.arcade.backend.lobby.GameType;
import com.arcade.backend.match.FinishedMatch;
import com.arcade.backend.match.PlayerOutcome;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reads and updates the {@code player_stats} table with plain SQL. */
@Repository
public class PlayerStatsRepository {

  // Rank is the position in the listing order. Ties on wins and losses are broken by display
  // name and then user id, so every player gets a distinct rank and the order is stable.
  private static final String RANKED =
      """
      SELECT ROW_NUMBER() OVER (
                 ORDER BY s.wins DESC, s.losses ASC, u.display_name ASC, s.user_id ASC) AS rank,
             s.user_id, u.display_name, s.wins, s.losses, s.draws, s.games_played
      FROM player_stats s
      JOIN users u ON u.id = s.user_id
      WHERE s.game = :game AND s.games_played > 0
      """;

  private final JdbcClient jdbc;

  public PlayerStatsRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Adds one finished match to the totals of its players. MANDATORY: it must run inside the
   * transaction that saves the match, so the totals and the match row commit or roll back together.
   *
   * <p>An abandoned match changes nothing, not even games played: nobody won or lost, and a game
   * that never really happened should not count against anyone. Resigned and timed-out matches
   * carry normal win and loss outcomes and are counted.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void recordMatch(FinishedMatch match) {
    if (match.players().stream().anyMatch(p -> p.outcome() == PlayerOutcome.ABANDONED)) {
      return;
    }
    for (FinishedMatch.Player player : match.players()) {
      jdbc.sql(
              """
              INSERT INTO player_stats (user_id, game, wins, losses, draws, games_played, updated_at)
              VALUES (:userId, :game, :wins, :losses, :draws, 1, :updatedAt)
              ON CONFLICT (user_id, game) DO UPDATE SET
                  wins = player_stats.wins + EXCLUDED.wins,
                  losses = player_stats.losses + EXCLUDED.losses,
                  draws = player_stats.draws + EXCLUDED.draws,
                  games_played = player_stats.games_played + 1,
                  updated_at = EXCLUDED.updated_at
              """)
          .param("userId", Long.parseLong(player.userId()))
          .param("game", match.game().name())
          .param("wins", player.outcome() == PlayerOutcome.WIN ? 1 : 0)
          .param("losses", player.outcome() == PlayerOutcome.LOSS ? 1 : 0)
          .param("draws", player.outcome() == PlayerOutcome.DRAW ? 1 : 0)
          .param("updatedAt", match.finishedAt().atOffset(ZoneOffset.UTC))
          .update();
    }
  }

  @Transactional(readOnly = true)
  public List<LeaderboardEntry> top(GameType game, int limit) {
    return jdbc.sql("SELECT * FROM (" + RANKED + ") r ORDER BY r.rank LIMIT :limit")
        .param("game", game.name())
        .param("limit", limit)
        .query(PlayerStatsRepository::toEntry)
        .list();
  }

  @Transactional(readOnly = true)
  public Optional<LeaderboardEntry> find(GameType game, long userId) {
    return jdbc.sql("SELECT * FROM (" + RANKED + ") r WHERE r.user_id = :userId")
        .param("game", game.name())
        .param("userId", userId)
        .query(PlayerStatsRepository::toEntry)
        .optional();
  }

  private static LeaderboardEntry toEntry(ResultSet rs, int row) throws SQLException {
    return new LeaderboardEntry(
        rs.getInt("rank"),
        rs.getLong("user_id"),
        rs.getString("display_name"),
        rs.getInt("wins"),
        rs.getInt("losses"),
        rs.getInt("draws"),
        rs.getInt("games_played"));
  }
}
