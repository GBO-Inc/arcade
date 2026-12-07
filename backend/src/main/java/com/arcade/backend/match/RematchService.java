package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
public class RematchService implements DisposableBean {

  private final MatchService matchService;
  private final SimpMessagingTemplate messagingTemplate;
  private final Clock clock;
  private final Duration rematchTimeout;
  private final ScheduledExecutorService scheduler =
      Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "rematch-request-timer");
        thread.setDaemon(true);
        return thread;
      });
  private final Map<UUID, PendingRematch> pending = new ConcurrentHashMap<>();
  private final Set<UUID> startedMatches = ConcurrentHashMap.newKeySet();

  public RematchService(
      MatchService matchService,
      SimpMessagingTemplate messagingTemplate,
      Clock clock,
      @Value("${arcade.match.rematch-timeout:30s}") Duration rematchTimeout) {
    this.matchService = matchService;
    this.messagingTemplate = messagingTemplate;
    this.clock = clock;
    this.rematchTimeout = rematchTimeout;
  }

  public synchronized void request(UUID matchId, String requesterId) {
    PendingRematch existing = pending.get(matchId);
    if (existing != null && existing.opponentId().equals(requesterId)) {
      // Both pressed Rematch before seeing the other's request: that is a yes from both.
      accept(matchId, requesterId);
      return;
    }
    if (startedMatches.contains(matchId) || existing != null) {
      throw MatchException.rematchNotAvailable();
    }
    FinishedMatch finished = matchService.validateRematchMatch(matchId, requesterId);
    String opponentId =
        finished.players().stream()
            .map(FinishedMatch.Player::userId)
            .filter(playerId -> !playerId.equals(requesterId))
            .findFirst()
            .orElseThrow(MatchException::rematchNotAvailable);
    Instant expiresAt = clock.instant().plus(rematchTimeout);
    ScheduledFuture<?> task =
        scheduler.schedule(
            () -> expire(matchId), Math.max(0L, rematchTimeout.toMillis()), TimeUnit.MILLISECONDS);
    pending.put(matchId, new PendingRematch(requesterId, opponentId, task));
    messagingTemplate.convertAndSendToUser(
        opponentId,
        "/queue/rematch",
        new RematchRequestedEvent("REMATCH_REQUESTED", matchId, requesterId, expiresAt));
  }

  public synchronized void accept(UUID matchId, String opponentId) {
    PendingRematch request = pending.get(matchId);
    if (request == null
        || !request.opponentId().equals(opponentId)
        || startedMatches.contains(matchId)) {
      throw MatchException.rematchNotAvailable();
    }
    cancelTask(request);
    pending.remove(matchId);
    UUID newMatchId = matchService.createRematch(matchId, request.requesterId());
    Match<?, ?> match = matchService.getLiveMatchForRematch(newMatchId);
    startedMatches.add(matchId);
    GameType game = match.getGameType();
    RematchStartedEvent event =
        new RematchStartedEvent("REMATCH_STARTED", matchId, newMatchId, game);
    messagingTemplate.convertAndSendToUser(request.requesterId(), "/queue/rematch", event);
    messagingTemplate.convertAndSendToUser(opponentId, "/queue/rematch", event);
  }

  public synchronized void decline(UUID matchId, String opponentId) {
    PendingRematch request = pending.get(matchId);
    if (request == null || !request.opponentId().equals(opponentId)) {
      throw MatchException.rematchNotAvailable();
    }
    cancelTask(request);
    pending.remove(matchId);
    messagingTemplate.convertAndSendToUser(
        request.requesterId(),
        "/queue/rematch",
        new RematchDeclinedEvent("REMATCH_DECLINED", matchId, "DECLINED"));
  }

  public synchronized void cancel(UUID matchId, String callerId) {
    PendingRematch request = pending.get(matchId);
    if (request == null
        || (!request.requesterId().equals(callerId) && !request.opponentId().equals(callerId))) {
      return;
    }
    cancelTask(request);
    pending.remove(matchId);
    String recipient =
        callerId.equals(request.requesterId()) ? request.opponentId() : request.requesterId();
    messagingTemplate.convertAndSendToUser(
        recipient,
        "/queue/rematch",
        new RematchCancelledEvent("REMATCH_CANCELLED", matchId, "CANCELLED"));
  }

  public synchronized void handlePlayerDisconnected(String playerId) {
    pending.forEach((matchId, request) -> {
      if (request.requesterId().equals(playerId) || request.opponentId().equals(playerId)) {
        cancelTask(request);
        pending.remove(matchId);
        String recipient =
            playerId.equals(request.requesterId()) ? request.opponentId() : request.requesterId();
        messagingTemplate.convertAndSendToUser(
            recipient,
            "/queue/rematch",
            new RematchCancelledEvent("REMATCH_CANCELLED", matchId, "LEFT"));
      }
    });
  }

  private synchronized void expire(UUID matchId) {
    PendingRematch request = pending.remove(matchId);
    if (request == null) {
      return;
    }
    cancelTask(request);
    messagingTemplate.convertAndSendToUser(
        request.requesterId(),
        "/queue/rematch",
        new RematchTimedOutEvent("REMATCH_TIMED_OUT", matchId, "NO_RESPONSE"));
  }

  private static void cancelTask(PendingRematch request) {
    if (request.task() != null) {
      request.task().cancel(false);
    }
  }

  @Override
  public void destroy() {
    pending.values().forEach(RematchService::cancelTask);
    pending.clear();
    scheduler.shutdownNow();
  }

  private record PendingRematch(String requesterId, String opponentId, ScheduledFuture<?> task) {}
}
