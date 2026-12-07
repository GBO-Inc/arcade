package com.arcade.backend.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.arcade.backend.lobby.GameType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class MatchHistoryServiceTest {

  private static final Instant FINISHED = Instant.parse("2026-12-03T10:00:00Z");

  private final MatchHistoryRepository history = mock(MatchHistoryRepository.class);
  private final FinishedMatchStore store = mock(FinishedMatchStore.class);
  private final MatchHistoryService service = new MatchHistoryService(history, store);

  @Test
  void pageSizeAboveFiftyIsCappedAtFifty() {
    when(history.count(7L, null)).thenReturn(120L);
    when(history.find(7L, null, 50, 0)).thenReturn(List.of());

    MatchHistoryPage page = service.mine(7L, null, 0, 500);

    assertThat(page.size()).isEqualTo(50);
    assertThat(page.totalItems()).isEqualTo(120L);
    assertThat(page.totalPages()).isEqualTo(3);
  }

  @Test
  void laterPagesSkipTheEarlierRows() {
    when(history.count(7L, GameType.TIC_TAC_TOE)).thenReturn(5L);

    service.mine(7L, GameType.TIC_TAC_TOE, 2, 2);

    verify(history).find(7L, GameType.TIC_TAC_TOE, 2, 4);
  }

  @Test
  void hugePageUsesAValidLongOffset() {
    when(history.count(7L, null)).thenReturn(0L);

    service.mine(7L, null, 107_374_183, 20);

    verify(history).find(7L, null, 20, 2_147_483_660L);
  }

  @Test
  void negativePageAndNonPositiveSizeAreBadRequests() {
    assertThatThrownBy(() -> service.mine(7L, null, -1, 20))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    assertThatThrownBy(() -> service.mine(7L, null, 0, 0))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    verify(history, never()).find(anyLong(), any(), anyInt(), anyLong());
  }

  @Test
  void recordOfAnUnknownMatchIsNotFound() {
    UUID id = UUID.randomUUID();
    when(store.findById(id)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.record(id, 7L))
        .isInstanceOfSatisfying(
            MatchException.class, ex -> assertThat(ex.getCode()).isEqualTo("MATCH_NOT_FOUND"));
  }

  @Test
  void recordIsOnlyForThePlayersOfTheMatch() {
    FinishedMatch match = finishedMatch();
    when(store.findById(match.id())).thenReturn(Optional.of(match));

    assertThatThrownBy(() -> service.record(match.id(), 99L))
        .isInstanceOfSatisfying(
            MatchException.class, ex -> assertThat(ex.getCode()).isEqualTo("NOT_PARTICIPANT"));
    verify(history, never()).displayNames(any());
  }

  @Test
  void recordCarriesThePlayersDisplayNames() {
    FinishedMatch match = finishedMatch();
    when(store.findById(match.id())).thenReturn(Optional.of(match));
    when(history.displayNames(List.of(7L, 8L))).thenReturn(Map.of(7L, "Alice", 8L, "Bob"));

    MatchRecordResponse record = service.record(match.id(), 8L);

    assertThat(record.players())
        .extracting(MatchRecordResponse.Player::displayName)
        .containsExactly("Alice", "Bob");
    assertThat(record.players())
        .extracting(MatchRecordResponse.Player::userId)
        .containsExactly(7L, 8L);
  }

  private static FinishedMatch finishedMatch() {
    return new FinishedMatch(
        UUID.randomUUID(),
        GameType.TIC_TAC_TOE,
        MatchStatus.FINISHED,
        MatchEndReason.WIN,
        FINISHED.minusSeconds(60),
        FINISHED,
        List.of(
            new FinishedMatch.Player("7", 0, PlayerOutcome.WIN),
            new FinishedMatch.Player("8", 1, PlayerOutcome.LOSS)),
        List.of());
  }
}
