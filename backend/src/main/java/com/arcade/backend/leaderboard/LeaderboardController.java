package com.arcade.backend.leaderboard;

import com.arcade.backend.lobby.GameType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/leaderboard")
public class LeaderboardController {

  private final LeaderboardService leaderboardService;

  public LeaderboardController(LeaderboardService leaderboardService) {
    this.leaderboardService = leaderboardService;
  }

  @GetMapping
  public LeaderboardResponse get(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "TIC_TAC_TOE") GameType game,
      @RequestParam(defaultValue = "20") int limit) {
    return leaderboardService.leaderboard(game, limit, Long.parseLong(jwt.getSubject()));
  }
}
