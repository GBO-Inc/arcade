package com.arcade.backend.match;

import com.arcade.backend.lobby.GameType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** A player's own finished matches: the paged list and one match with its moves. */
@Service
public class MatchHistoryService {

  public static final int MAX_SIZE = 50;

  private final MatchHistoryRepository history;
  private final FinishedMatchStore store;

  public MatchHistoryService(MatchHistoryRepository history, FinishedMatchStore store) {
    this.history = history;
    this.store = store;
  }

  /** {@code game} null means every game. A size above {@link #MAX_SIZE} is lowered to it. */
  public MatchHistoryPage mine(long callerId, GameType game, int page, int size) {
    if (page < 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page must be 0 or more");
    }
    if (size < 1) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "size must be 1 or more");
    }
    int cappedSize = Math.min(size, MAX_SIZE);
    long offset = (long) page * cappedSize;
    long total = history.count(callerId, game);
    List<MatchHistoryItem> items = history.find(callerId, game, cappedSize, offset);
    int totalPages = (int) ((total + cappedSize - 1) / cappedSize);
    return new MatchHistoryPage(items, page, cappedSize, total, totalPages);
  }

  public MatchRecordResponse record(UUID matchId, long callerId) {
    FinishedMatch match = store.findById(matchId).orElseThrow(MatchException::notFound);
    List<Long> playerIds =
        match.players().stream().map(player -> Long.parseLong(player.userId())).toList();
    if (!playerIds.contains(callerId)) {
      throw MatchException.notParticipant();
    }
    Map<Long, String> names = history.displayNames(playerIds);
    return new MatchRecordResponse(
        match.id(),
        match.game(),
        match.status(),
        match.result(),
        match.startedAt(),
        match.finishedAt(),
        match.players().stream()
            .map(player -> {
              long id = Long.parseLong(player.userId());
              return new MatchRecordResponse.Player(
                  id, names.get(id), player.seat(), player.outcome());
            })
            .toList(),
        match.moves().stream()
            .map(move ->
                new MatchRecordResponse.Move(
                    move.number(),
                    Long.parseLong(move.playerId()),
                    move.payload(),
                    move.createdAt()))
            .toList());
  }
}
