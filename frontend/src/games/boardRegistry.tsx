import { isValidElement, type ComponentType, type ReactNode } from 'react';
import type { GameType, MatchState } from './matchTypes';
import { TicTacToeBoard } from './TicTacToeBoard';

export interface BoardProps {
  match: MatchState;
  myPlayerId: string;
  /** Sends the game-specific move to the server; the board never changes its own state. */
  onMove: (move: unknown) => void;
  /** The move the server confirmed last, in the game's own move shape, for highlighting. */
  lastMove?: unknown;
}

export interface GameEntry {
  displayName: string;
  rulesSummary: string;
  icon: ReactNode;
  board: ComponentType<BoardProps>;
  minPlayers: number;
  maxPlayers: number;
}

/** Game types without an entry are not offered in the picker and have no board yet. */
export const games: Partial<Record<GameType, GameEntry>> = {
  TIC_TAC_TOE: {
    displayName: 'Tic-Tac-Toe',
    rulesSummary: 'Place three marks in a row to win.',
    icon: (
      <span
        aria-hidden="true"
        className="inline-flex size-ui-10 items-center justify-center rounded-ui-md bg-ui-primary-surface font-bold text-ui-primary"
      >
        X O
      </span>
    ),
    board: TicTacToeBoard,
    minPlayers: 2,
    maxPlayers: 2,
  },
};

export interface ListedGame extends GameEntry {
  id: GameType;
}

export function listGames(): ListedGame[] {
  return (Object.keys(games) as GameType[]).flatMap((id) => {
    const game = games[id];
    return game ? [{ id, ...game }] : [];
  });
}

/** Takes a plain string because the server may send a game this client does not know yet. */
export function getGame(gameId: string): GameEntry | undefined {
  return Object.prototype.hasOwnProperty.call(games, gameId)
    ? games[gameId as GameType]
    : undefined;
}

export function getGameDisplayName(gameId: string): string {
  return getGame(gameId)?.displayName ?? gameId;
}

export function validateGameRegistry(registry: unknown): void {
  if (!isRecord(registry)) {
    throw new TypeError('Game registry must be an object');
  }

  for (const [gameId, value] of Object.entries(registry)) {
    if (!isRecord(value)) {
      throw new TypeError(`Game "${gameId}" must have a registry entry`);
    }

    if (!isBoardComponent(value.board)) {
      throw new TypeError(`Game "${gameId}" must have a board component`);
    }
    if (
      typeof value.displayName !== 'string' ||
      value.displayName.trim() === '' ||
      typeof value.rulesSummary !== 'string' ||
      value.rulesSummary.trim() === '' ||
      !isValidElement(value.icon) ||
      typeof value.minPlayers !== 'number' ||
      !Number.isInteger(value.minPlayers) ||
      value.minPlayers < 1 ||
      typeof value.maxPlayers !== 'number' ||
      !Number.isInteger(value.maxPlayers) ||
      value.maxPlayers < value.minPlayers
    ) {
      throw new TypeError(`Game "${gameId}" has invalid registry metadata`);
    }
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function isBoardComponent(value: unknown): boolean {
  if (typeof value === 'function') {
    return true;
  }
  if (!isRecord(value) || typeof value.$$typeof !== 'symbol') {
    return false;
  }

  return (
    value.$$typeof === Symbol.for('react.forward_ref') ||
    value.$$typeof === Symbol.for('react.lazy') ||
    value.$$typeof === Symbol.for('react.memo')
  );
}
