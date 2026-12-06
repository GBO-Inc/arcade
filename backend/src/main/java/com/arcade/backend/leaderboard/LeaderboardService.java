package com.arcade.backend.leaderboard;

import com.arcade.backend.lobby.GameType;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LeaderboardService {

  public static final int DEFAULT_LIMIT = 20;
  public static final int MAX_LIMIT = 100;

  private final PlayerStatsRepository stats;

  public LeaderboardService(PlayerStatsRepository stats) {
    this.stats = stats;
  }

  public LeaderboardResponse leaderboard(GameType game, int limit, long callerId) {
    if (limit < 1 || limit > MAX_LIMIT) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIMIT);
    }
    List<LeaderboardEntry> entries = stats.top(game, limit);
    // A caller already in the list needs no second query.
    LeaderboardEntry me =
        entries.stream()
            .filter(entry -> entry.userId() == callerId)
            .findFirst()
            .orElseGet(() -> stats.find(game, callerId).orElse(null));
    return new LeaderboardResponse(game, entries, me);
  }
}
