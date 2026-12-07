export type GameType = 'TIC_TAC_TOE' | 'CONNECT_FOUR' | 'CHECKERS';

export interface RegisterRequest {
  username: string;
  email: string;
  password: string;
}

export interface LoginRequest {
  username: string;
  password: string;
}

export interface LoginResponse {
  accessToken: string;
}

export interface Profile {
  id: number;
  displayName: string;
  avatarColour: string | null;
  createdAt: string;
}

export interface ProfileUpdate {
  displayName: string;
  avatarColour: string;
}

export type RoomStatus = 'OPEN' | 'FULL' | 'STARTED' | 'CLOSED';

export interface RoomSeat {
  userId: number;
  displayName: string;
  avatarColour: string | null;
  ready: boolean;
}

/** `GET /api/rooms/{id}` and the `room` of a `ROOM_UPDATED` event. */
export interface RoomDetail {
  id: number;
  code: string;
  gameType: GameType;
  status: RoomStatus;
  creatorId: number;
  capacity: number;
  matchId: string | null;
  seats: RoomSeat[];
}

/** One row of `GET /api/leaderboard`. Rank 1 is the best player. */
export interface LeaderboardEntry {
  rank: number;
  userId: number;
  displayName: string;
  wins: number;
  losses: number;
  draws: number;
  gamesPlayed: number;
}

/** `GET /api/leaderboard?game=&limit=`. `me` is null when the caller has no finished games. */
export interface LeaderboardResponse {
  game: GameType;
  entries: LeaderboardEntry[];
  me: LeaderboardEntry | null;
}

/** What a finished match meant for one player. */
export type PlayerOutcome = 'WIN' | 'LOSS' | 'DRAW' | 'ABANDONED';

/** How a stored match ended. */
export type MatchEndReason =
  'WIN' | 'DRAW' | 'RESIGNED' | 'TIMEOUT' | 'ABANDONED';

/** One row of `GET /api/matches/mine`, seen from the caller's side. */
export interface MatchHistoryItem {
  matchId: string;
  game: GameType;
  outcome: PlayerOutcome;
  result: MatchEndReason;
  opponentId: number | null;
  opponentName: string | null;
  finishedAt: string;
  moveCount: number;
}

/** `GET /api/matches/mine?page=&size=&game=`. `page` starts at 0; `size` is at most 50. */
export interface MatchHistoryPage {
  items: MatchHistoryItem[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

/** `GET /api/matches/{id}/record`: a stored match with every move, for its players only. */
export interface MatchRecord {
  matchId: string;
  game: GameType;
  status: 'FINISHED' | 'ABANDONED';
  result: MatchEndReason;
  startedAt: string | null;
  finishedAt: string;
  players: {
    userId: number;
    displayName: string;
    seat: number;
    outcome: PlayerOutcome;
  }[];
  /** `move` is the game's own move shape, e.g. `{ row, col }` for tic-tac-toe. */
  moves: {
    number: number;
    playerId: number;
    move: unknown;
    playedAt: string;
  }[];
}
