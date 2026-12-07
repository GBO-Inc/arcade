package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

  private final MatchService matchService;
  private final MatchHistoryService historyService;

  public MatchController(MatchService matchService, MatchHistoryService historyService) {
    this.matchService = matchService;
    this.historyService = historyService;
  }

  @GetMapping("/{id}")
  public MatchStateResponse get(@PathVariable UUID id, Principal principal) {
    return matchService.getState(id, principal.getName());
  }

  @GetMapping("/mine")
  public MatchHistoryPage mine(
      Principal principal,
      @RequestParam(required = false) GameType game,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    return historyService.mine(Long.parseLong(principal.getName()), game, page, size);
  }

  @GetMapping("/{id}/record")
  public MatchRecordResponse record(@PathVariable UUID id, Principal principal) {
    return historyService.record(id, Long.parseLong(principal.getName()));
  }
}
