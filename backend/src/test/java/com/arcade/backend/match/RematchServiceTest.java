package com.arcade.backend.match;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.arcade.backend.lobby.GameType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;

class RematchServiceTest {

  private MatchService matchService;
  private SimpMessagingTemplate messagingTemplate;
  private RematchService rematchService;

  @BeforeEach
  void setUp() {
    matchService = mock(MatchService.class);
    messagingTemplate = mock(SimpMessagingTemplate.class);
    rematchService =
        new RematchService(
            matchService,
            messagingTemplate,
            Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC),
            Duration.ofMillis(30));
  }

  @AfterEach
  void tearDown() {
    rematchService.destroy();
  }

  @Test
  void requestSendsOpponentPromptAndAcceptStartsOneNewMatch() throws Exception {
    UUID matchId = UUID.randomUUID();
    UUID newMatchId = UUID.randomUUID();
    FinishedMatch finished = finished(matchId);
    Match<?, ?> newMatch = mock(Match.class);
    when(matchService.validateRematchMatch(matchId, "7")).thenReturn(finished);
    when(matchService.createRematch(matchId, "7")).thenReturn(newMatchId);
    doReturn(newMatch).when(matchService).getLiveMatchForRematch(newMatchId);
    when(newMatch.getGameType()).thenReturn(GameType.TIC_TAC_TOE);

    rematchService.request(matchId, "7");
    verify(messagingTemplate)
        .convertAndSendToUser(
            eq("8"),
            eq("/queue/rematch"),
            org.mockito.ArgumentMatchers.argThat(event -> event instanceof RematchRequestedEvent));

    rematchService.accept(matchId, "8");
    verify(messagingTemplate)
        .convertAndSendToUser(
            eq("7"),
            eq("/queue/rematch"),
            org.mockito.ArgumentMatchers.argThat(event ->
                event instanceof RematchStartedEvent
                    && ((RematchStartedEvent) event).newMatchId().equals(newMatchId)));

    assertThatThrownBy(() -> rematchService.request(matchId, "7"))
        .isInstanceOf(MatchException.class)
        .extracting(ex -> ((MatchException) ex).getCode())
        .isEqualTo("REMATCH_NOT_AVAILABLE");
  }

  @Test
  void requestsFromBothPlayersStartTheRematch() {
    UUID matchId = UUID.randomUUID();
    UUID newMatchId = UUID.randomUUID();
    FinishedMatch finished = finished(matchId);
    Match<?, ?> newMatch = mock(Match.class);
    when(matchService.validateRematchMatch(matchId, "7")).thenReturn(finished);
    when(matchService.createRematch(matchId, "7")).thenReturn(newMatchId);
    doReturn(newMatch).when(matchService).getLiveMatchForRematch(newMatchId);
    when(newMatch.getGameType()).thenReturn(GameType.TIC_TAC_TOE);

    rematchService.request(matchId, "7");
    rematchService.request(matchId, "8");

    for (String player : List.of("7", "8")) {
      verify(messagingTemplate)
          .convertAndSendToUser(
              eq(player),
              eq("/queue/rematch"),
              org.mockito.ArgumentMatchers.argThat(event ->
                  event instanceof RematchStartedEvent
                      && ((RematchStartedEvent) event).newMatchId().equals(newMatchId)));
    }
  }

  @Test
  void declineClearsPendingAndNotifiesRequester() {
    UUID matchId = UUID.randomUUID();
    when(matchService.validateRematchMatch(matchId, "7")).thenReturn(finished(matchId));

    rematchService.request(matchId, "7");
    rematchService.decline(matchId, "8");

    verify(messagingTemplate)
        .convertAndSendToUser(
            eq("7"),
            eq("/queue/rematch"),
            org.mockito.ArgumentMatchers.argThat(event ->
                event instanceof RematchDeclinedEvent
                    && "DECLINED".equals(((RematchDeclinedEvent) event).reason())));
  }

  @Test
  void timeoutClearsPendingAndNotifiesRequester() throws Exception {
    UUID matchId = UUID.randomUUID();
    when(matchService.validateRematchMatch(matchId, "7")).thenReturn(finished(matchId));

    rematchService.request(matchId, "7");
    Thread.sleep(80);

    verify(messagingTemplate)
        .convertAndSendToUser(
            eq("7"),
            eq("/queue/rematch"),
            org.mockito.ArgumentMatchers.argThat(event ->
                event instanceof RematchTimedOutEvent
                    && "NO_RESPONSE".equals(((RematchTimedOutEvent) event).reason())));
  }

  @Test
  void disconnectCancelsPendingAndNotifiesRemainingPlayer() {
    UUID matchId = UUID.randomUUID();
    when(matchService.validateRematchMatch(matchId, "7")).thenReturn(finished(matchId));

    rematchService.request(matchId, "7");
    rematchService.handlePlayerDisconnected("8");

    verify(messagingTemplate)
        .convertAndSendToUser(
            eq("7"),
            eq("/queue/rematch"),
            org.mockito.ArgumentMatchers.argThat(event ->
                event instanceof RematchCancelledEvent
                    && "LEFT".equals(((RematchCancelledEvent) event).reason())));
  }

  private static FinishedMatch finished(UUID matchId) {
    return new FinishedMatch(
        matchId,
        GameType.TIC_TAC_TOE,
        MatchStatus.FINISHED,
        MatchEndReason.WIN,
        Instant.parse("2026-12-01T11:50:00Z"),
        Instant.parse("2026-12-01T12:00:00Z"),
        List.of(
            new FinishedMatch.Player("7", 0, PlayerOutcome.WIN),
            new FinishedMatch.Player("8", 1, PlayerOutcome.LOSS)),
        List.of());
  }
}
