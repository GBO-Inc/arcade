import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  getMyMatches,
  type MatchHistoryItem,
  type MatchHistoryPage,
  type PlayerOutcome,
} from '../api/matches';
import { Button, Card } from '../components/ui';
import type { GameType } from '../contract';
import { getGameDisplayName, listGames } from '../games/boardRegistry';

const PAGE_SIZE = 20;

// The label carries the meaning; the colour only repeats it.
const OUTCOMES: Record<PlayerOutcome, { label: string; className: string }> = {
  WIN: {
    label: 'Win',
    className:
      'border-ui-success-border bg-ui-success-surface text-ui-success-text',
  },
  LOSS: {
    label: 'Loss',
    className: 'border-ui-error-border bg-ui-error-surface text-ui-error-text',
  },
  DRAW: {
    label: 'Draw',
    className: 'border-ui-info-border bg-ui-info-surface text-ui-info-text',
  },
  ABANDONED: {
    label: 'Abandoned',
    className: 'border-ui-border bg-ui-surface-raised text-ui-muted',
  },
};

/** What one request returned, tagged with the filter and page it was made for. */
interface Loaded {
  key: string;
  history: MatchHistoryPage | null;
  error: string | null;
}

export function HistoryPage() {
  const [game, setGame] = useState<GameType | undefined>(undefined);
  const [page, setPage] = useState(0);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const key = `${game ?? ''}/${page}`;
  // A result for an earlier filter or page counts as still loading.
  const current = loaded?.key === key ? loaded : null;
  const history = current?.history ?? null;
  const error = current?.error ?? null;

  useEffect(() => {
    let active = true;
    getMyMatches(page, PAGE_SIZE, game)
      .then((result) => {
        if (active) {
          setLoaded({ key, history: result, error: null });
        }
      })
      .catch((loadError: unknown) => {
        if (active) {
          setLoaded({
            key,
            history: null,
            error:
              loadError instanceof Error
                ? loadError.message
                : 'Could not load your matches',
          });
        }
      });
    return () => {
      active = false;
    };
  }, [game, page, key]);

  function changeGame(value: string) {
    setGame(value === '' ? undefined : (value as GameType));
    setPage(0);
  }

  return (
    <div className="mx-auto max-w-3xl space-y-ui-4">
      <h1 className="text-ui-xl font-bold">History</h1>
      <label className="flex items-center gap-ui-2 text-ui-sm">
        Game
        <select
          value={game ?? ''}
          onChange={(event) => changeGame(event.target.value)}
          className="rounded-ui-md border border-ui-border bg-ui-surface px-ui-2 py-ui-1"
        >
          <option value="">All games</option>
          {listGames().map((listed) => (
            <option key={listed.id} value={listed.id}>
              {listed.displayName}
            </option>
          ))}
        </select>
      </label>
      {error ? (
        <p role="alert">{error}</p>
      ) : !history ? (
        <p>Loading matches…</p>
      ) : history.items.length === 0 ? (
        <Card>
          <p>You have not finished any matches yet.</p>
          <p className="text-ui-sm text-ui-muted">
            Play one from the <Link to="/lobby">lobby</Link> and it will show up
            here.
          </p>
        </Card>
      ) : (
        <>
          <HistoryTable items={history.items} />
          <nav aria-label="Pages" className="flex items-center justify-between">
            <Button
              variant="secondary"
              size="sm"
              disabled={page === 0}
              onClick={() => setPage(page - 1)}
            >
              Previous
            </Button>
            <span className="text-ui-sm text-ui-muted">
              Page {history.page + 1} of {history.totalPages}
            </span>
            <Button
              variant="secondary"
              size="sm"
              disabled={page + 1 >= history.totalPages}
              onClick={() => setPage(page + 1)}
            >
              Next
            </Button>
          </nav>
        </>
      )}
    </div>
  );
}

function HistoryTable({ items }: { items: MatchHistoryItem[] }) {
  return (
    <table className="w-full text-left text-ui-sm">
      <caption className="sr-only">Your finished matches, newest first</caption>
      <thead>
        <tr className="border-b border-ui-border text-ui-muted">
          <th scope="col" className="py-ui-2">
            Date
          </th>
          <th scope="col">Game</th>
          <th scope="col">Opponent</th>
          <th scope="col">Outcome</th>
          <th scope="col">Moves</th>
        </tr>
      </thead>
      <tbody>
        {items.map((match) => (
          <tr key={match.matchId} className="border-b border-ui-border">
            <td className="py-ui-2">
              {new Date(match.finishedAt).toLocaleString()}
            </td>
            <td>{getGameDisplayName(match.game)}</td>
            <td>{match.opponentName ?? 'Unknown player'}</td>
            <td>
              <OutcomeLabel outcome={match.outcome} />
            </td>
            <td>{match.moveCount}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function OutcomeLabel({ outcome }: { outcome: PlayerOutcome }) {
  const { label, className } = OUTCOMES[outcome];
  return (
    <span
      className={`rounded-ui-md border px-ui-2 py-ui-1 font-bold ${className}`}
    >
      {label}
    </span>
  );
}
