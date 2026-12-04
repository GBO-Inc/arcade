package com.arcade.backend.match;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.arcade.backend.engine.tictactoe.TicTacToeMove;
import com.arcade.backend.lobby.GameType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MatchRecorderTest {

  private static final Instant START = Instant.parse("2026-12-03T10:00:00Z");

  private final FinishedMatchStore store = mock(FinishedMatchStore.class);
  private final MatchRecorder recorder = new MatchRecorder(store, new ObjectMapper());

  @Test
  void winIsRecordedWithPlayersOutcomesAndOrderedMoves() {
    Match<String, TicTacToeMove> match = playedMatch();
    match.finish(START.plusSeconds(30));

    recorder.record(match, result(match, MatchFinalResult.Outcome.WIN, "202"));

    FinishedMatch saved = captureSaved();
    assertThat(saved.id()).isEqualTo(match.getId());
    assertThat(saved.game()).isEqualTo(GameType.TIC_TAC_TOE);
    assertThat(saved.status()).isEqualTo(MatchStatus.FINISHED);
    assertThat(saved.result()).isEqualTo(MatchEndReason.WIN);
    assertThat(saved.startedAt()).isEqualTo(START);
    assertThat(saved.finishedAt()).isEqualTo(START.plusSeconds(30));
    assertThat(saved.players())
        .containsExactly(
            new FinishedMatch.Player("101", 0, PlayerOutcome.LOSS),
            new FinishedMatch.Player("202", 1, PlayerOutcome.WIN));
    assertThat(saved.moves())
        .extracting(FinishedMatch.Move::number, FinishedMatch.Move::playerId)
        .containsExactly(tuple(1, "101"), tuple(2, "202"));
    assertThat(saved.moves().get(0).payload().toString()).isEqualTo("{\"row\":0,\"col\":0}");
    assertThat(saved.moves().get(1).createdAt()).isEqualTo(START.plusSeconds(2));
  }

  @Test
  void drawAndAbandonGiveEveryPlayerTheSameOutcome() {
    Match<String, TicTacToeMove> drawn = playedMatch();
    drawn.finish(START.plusSeconds(30));
    recorder.record(drawn, result(drawn, MatchFinalResult.Outcome.DRAW, null));

    Match<String, TicTacToeMove> abandoned = playedMatch();
    abandoned.abandon(START.plusSeconds(60));
    recorder.record(abandoned, result(abandoned, MatchFinalResult.Outcome.ABANDONED, null));

    ArgumentCaptor<FinishedMatch> captor = ArgumentCaptor.forClass(FinishedMatch.class);
    verify(store, times(2)).save(captor.capture());
    assertThat(captor.getAllValues().get(0).result()).isEqualTo(MatchEndReason.DRAW);
    assertThat(captor.getAllValues().get(0).players())
        .extracting(FinishedMatch.Player::outcome)
        .containsOnly(PlayerOutcome.DRAW);
    assertThat(captor.getAllValues().get(1).status()).isEqualTo(MatchStatus.ABANDONED);
    assertThat(captor.getAllValues().get(1).result()).isEqualTo(MatchEndReason.ABANDONED);
    assertThat(captor.getAllValues().get(1).players())
        .extracting(FinishedMatch.Player::outcome)
        .containsOnly(PlayerOutcome.ABANDONED);
  }

  @Test
  void aFailedSaveIsRetriedOnce() {
    doThrow(new IllegalStateException("db down")).doNothing().when(store).save(any());
    Match<String, TicTacToeMove> match = playedMatch();
    match.finish(START.plusSeconds(30));

    recorder.record(match, result(match, MatchFinalResult.Outcome.WIN, "101"));

    verify(store, times(2)).save(any());
  }

  @Test
  void aSecondFailureIsLoggedAndNeverThrown() {
    doThrow(new IllegalStateException("db down")).when(store).save(any());
    Match<String, TicTacToeMove> match = playedMatch();
    match.finish(START.plusSeconds(30));

    assertThatCode(() -> recorder.record(match, result(match, MatchFinalResult.Outcome.WIN, "101")))
        .doesNotThrowAnyException();
    verify(store, times(2)).save(any());
  }

  @Test
  void aSuccessfulSaveIsNotRepeated() {
    doNothing().when(store).save(any());
    Match<String, TicTacToeMove> match = playedMatch();
    match.finish(START.plusSeconds(30));

    recorder.record(match, result(match, MatchFinalResult.Outcome.WIN, "101"));

    verify(store, times(1)).save(any());
  }

  private Match<String, TicTacToeMove> playedMatch() {
    Match<String, TicTacToeMove> match =
        new Match<>(UUID.randomUUID(), 1L, GameType.TIC_TAC_TOE, List.of("101", "202"), "s0");
    match.markPlayerConnected("101", START.minusSeconds(5));
    match.markPlayerConnected("202", START);
    match.recordMove(new TicTacToeMove(0, 0), "s1", START.plusSeconds(1));
    match.recordMove(new TicTacToeMove(1, 1), "s2", START.plusSeconds(2));
    return match;
  }

  private static MatchFinalResult result(
      Match<?, ?> match, MatchFinalResult.Outcome outcome, String winnerId) {
    return new MatchFinalResult(
        match.getId(),
        match.getRoomId(),
        match.getGameType(),
        match.getPlayers(),
        outcome,
        winnerId,
        "test");
  }

  private FinishedMatch captureSaved() {
    ArgumentCaptor<FinishedMatch> captor = ArgumentCaptor.forClass(FinishedMatch.class);
    verify(store).save(captor.capture());
    assertThat(captor.getAllValues()).hasSize(1);
    return captor.getValue();
  }
}
