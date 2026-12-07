import type { GameType, MatchHistoryPage } from '../contract';
import type { MatchState } from '../games/matchTypes';
import { apiClient } from './client';

export type {
  MatchHistoryItem,
  MatchHistoryPage,
  PlayerOutcome,
} from '../contract';

export function getMatch(matchId: string) {
  return apiClient.get<MatchState>(`/api/matches/${matchId}`);
}

/** The caller's finished matches, newest first. `game` undefined means every game. */
export function getMyMatches(page = 0, size = 20, game?: GameType) {
  const query = new URLSearchParams({ page: String(page), size: String(size) });
  if (game) {
    query.set('game', game);
  }
  return apiClient.get<MatchHistoryPage>(
    `/api/matches/mine?${query.toString()}`,
  );
}
