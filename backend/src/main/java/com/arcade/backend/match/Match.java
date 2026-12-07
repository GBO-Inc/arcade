package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.locks.ReentrantLock;

public class Match<TState, TMove> {

  private final UUID id;
  private final long roomId;
  private final GameType gameType;
  private final List<String> players;
  private final MatchStateMachine stateMachine;
  private final Set<String> connectedPlayers = new HashSet<>();
  private final List<PlayedMove<TMove>> moves = new ArrayList<>();
  private final ReentrantLock lock = new ReentrantLock();
  private final Map<String, ScheduledFuture<?>> disconnectTimeoutTasks = new HashMap<>();

  private TState state;
  private String currentTurnPlayerId;
  private boolean resultPublished = false;
  private Instant startedAt;
  private Instant finishedAt;

  public Match(
      UUID id, long roomId, GameType gameType, List<String> orderedPlayers, TState initialState) {
    if (orderedPlayers == null || orderedPlayers.size() != 2) {
      throw new IllegalArgumentException("Exactly 2 players are required");
    }
    this.id = id;
    this.roomId = roomId;
    this.gameType = gameType;
    this.players = List.copyOf(orderedPlayers);
    this.stateMachine = new MatchStateMachine();
    this.state = initialState;
    this.currentTurnPlayerId = orderedPlayers.get(0);
  }

  public ReentrantLock getLock() {
    return lock;
  }

  public UUID getId() {
    return id;
  }

  public long getRoomId() {
    return roomId;
  }

  public GameType getGameType() {
    return gameType;
  }

  public List<String> getPlayers() {
    return players;
  }

  public MatchStatus getStatus() {
    return stateMachine.getCurrentState();
  }

  public TState getState() {
    return state;
  }

  public String getCurrentTurnPlayerId() {
    return currentTurnPlayerId;
  }

  public List<TMove> getMoves() {
    return moves.stream().map(PlayedMove::move).toList();
  }

  /** The moves in the order they were played, with who played them and when. */
  public List<PlayedMove<TMove>> getPlayedMoves() {
    return Collections.unmodifiableList(moves);
  }

  /** When both players were first connected; null if the match never started. */
  public Instant getStartedAt() {
    return startedAt;
  }

  /** When the match finished or was abandoned; null while it is live. */
  public Instant getFinishedAt() {
    return finishedAt;
  }

  public Set<String> getConnectedPlayers() {
    return Collections.unmodifiableSet(connectedPlayers);
  }

  public boolean isTerminal() {
    MatchStatus status = stateMachine.getCurrentState();
    return status == MatchStatus.FINISHED || status == MatchStatus.ABANDONED;
  }

  public void markPlayerConnected(String playerId, Instant now) {
    if (!players.contains(playerId)) {
      throw new IllegalArgumentException("Player is not part of this match: " + playerId);
    }
    if (isTerminal()) {
      return;
    }
    connectedPlayers.add(playerId);
    cancelDisconnectTimeout(playerId);
    if (stateMachine.getCurrentState() == MatchStatus.WAITING
        && connectedPlayers.containsAll(players)) {
      stateMachine.transitionTo(MatchStatus.IN_PROGRESS);
      startedAt = now;
    }
  }

  /** Returns true if the player was an active participant and is now marked disconnected. */
  public boolean markPlayerDisconnected(String playerId) {
    if (!players.contains(playerId) || isTerminal()) {
      return false;
    }
    return connectedPlayers.remove(playerId);
  }

  public boolean isPlayerConnected(String playerId) {
    return connectedPlayers.contains(playerId);
  }

  public void setDisconnectTimeoutTask(String playerId, ScheduledFuture<?> task) {
    cancelDisconnectTimeout(playerId);
    disconnectTimeoutTasks.put(playerId, task);
  }

  public void cancelDisconnectTimeout(String playerId) {
    ScheduledFuture<?> existing = disconnectTimeoutTasks.remove(playerId);
    if (existing != null) {
      existing.cancel(false);
    }
  }

  public void cancelAllDisconnectTimeouts() {
    for (ScheduledFuture<?> task : disconnectTimeoutTasks.values()) {
      task.cancel(false);
    }
    disconnectTimeoutTasks.clear();
  }

  public boolean areAllPlayersDisconnected() {
    return connectedPlayers.isEmpty();
  }

  public void recordMove(TMove move, TState newState, Instant playedAt) {
    this.moves.add(new PlayedMove<>(currentTurnPlayerId, move, playedAt));
    this.state = newState;
    this.currentTurnPlayerId =
        players.get(0).equals(currentTurnPlayerId) ? players.get(1) : players.get(0);
  }

  public void finish(Instant now) {
    cancelAllDisconnectTimeouts();
    stateMachine.transitionTo(MatchStatus.FINISHED);
    finishedAt = now;
  }

  public void abandon(Instant now) {
    cancelAllDisconnectTimeouts();
    stateMachine.transitionTo(MatchStatus.ABANDONED);
    finishedAt = now;
  }

  /** Ensures final result publication happens at most once per match. */
  public boolean claimResultPublication() {
    if (resultPublished) {
      return false;
    }
    resultPublished = true;
    return true;
  }
}
