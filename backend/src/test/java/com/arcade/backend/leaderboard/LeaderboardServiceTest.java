package com.arcade.backend.leaderboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.arcade.backend.lobby.GameType;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class LeaderboardServiceTest {

  private final PlayerStatsRepository stats = mock(PlayerStatsRepository.class);
  private final LeaderboardService service = new LeaderboardService(stats);

  @Test
  void limitOutsideOneToOneHundredIsRejected() {
    for (int limit : new int[] {0, -1, 101}) {
      assertThatThrownBy(() -> service.leaderboard(GameType.TIC_TAC_TOE, limit, 1L))
          .isInstanceOfSatisfying(
              ResponseStatusException.class,
              ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }
  }

  @Test
  void callerInsideTheListIsNotLookedUpAgain() {
    LeaderboardEntry alice = entry(1, 1L, "Alice");
    when(stats.top(GameType.TIC_TAC_TOE, 20)).thenReturn(List.of(alice, entry(2, 2L, "Bob")));

    LeaderboardResponse response = service.leaderboard(GameType.TIC_TAC_TOE, 20, 1L);

    assertThat(response.me()).isEqualTo(alice);
    verify(stats, never()).find(GameType.TIC_TAC_TOE, 1L);
  }

  @Test
  void callerOutsideTheListIsLookedUpAndNullWithoutGames() {
    LeaderboardEntry bob = entry(2, 2L, "Bob");
    when(stats.top(GameType.TIC_TAC_TOE, 1)).thenReturn(List.of(entry(1, 1L, "Alice")));
    when(stats.find(GameType.TIC_TAC_TOE, 2L)).thenReturn(Optional.of(bob));
    when(stats.find(GameType.TIC_TAC_TOE, 3L)).thenReturn(Optional.empty());

    assertThat(service.leaderboard(GameType.TIC_TAC_TOE, 1, 2L).me()).isEqualTo(bob);
    assertThat(service.leaderboard(GameType.TIC_TAC_TOE, 1, 3L).me()).isNull();
  }

  private static LeaderboardEntry entry(int rank, long id, String name) {
    return new LeaderboardEntry(rank, id, name, 1, 0, 0, 1);
  }
}
