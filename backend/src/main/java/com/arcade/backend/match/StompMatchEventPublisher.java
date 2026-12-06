package com.arcade.backend.match;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class StompMatchEventPublisher implements MatchEventPublisher {

  private final SimpMessagingTemplate messagingTemplate;

  public StompMatchEventPublisher(SimpMessagingTemplate messagingTemplate) {
    this.messagingTemplate = messagingTemplate;
  }

  @Override
  public void publishMoveApplied(MatchMoveEvent event) {
    messagingTemplate.convertAndSend(
        "/topic/matches/" + event.match().matchId(), event);
  }

  @Override
  public void publishMatchEnded(MatchFinalResult result) {
    messagingTemplate.convertAndSend(
        "/topic/matches/" + result.matchId(), result);
    for (String player : result.players()) {
      messagingTemplate.convertAndSendToUser(
          player, "/queue/match-result", result);
    }
  }

  @Override
  public void publishMatchState(MatchStateResponse state) {
    messagingTemplate.convertAndSend(
        "/topic/matches/" + state.matchId(), state);
  }
}