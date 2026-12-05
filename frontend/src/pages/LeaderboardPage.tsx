import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  getLeaderboard,
  type LeaderboardEntry,
  type LeaderboardResponse,
} from '../api/leaderboard';
import { Card } from '../components/ui';
import { useAuth } from '../hooks/auth';

export function LeaderboardPage() {
  const { user } = useAuth();
  const viewerId = user?.id === undefined ? null : Number(user.id);
  const [board, setBoard] = useState<LeaderboardResponse | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    getLeaderboard('TIC_TAC_TOE')
      .then((loaded) => {
        if (active) {
          setBoard(loaded);
        }
      })
      .catch((loadError: unknown) => {
        if (active) {
          setError(
            loadError instanceof Error
              ? loadError.message
              : 'Could not load the leaderboard',
          );
        }
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="mx-auto max-w-3xl space-y-ui-4">
      <h1 className="text-ui-xl font-bold">Leaderboard</h1>
      <p className="text-ui-sm text-ui-muted">Tic-Tac-Toe</p>
      {error ? (
        <p role="alert">{error}</p>
      ) : !board ? (
        <p>Loading leaderboard…</p>
      ) : board.entries.length === 0 ? (
        <Card>
          <p>No games have been played yet.</p>
          <p className="text-ui-sm text-ui-muted">
            Finish a match in the <Link to="/lobby">lobby</Link> to appear here.
          </p>
        </Card>
      ) : (
        <LeaderboardTable board={board} viewerId={viewerId} />
      )}
    </div>
  );
}

function LeaderboardTable({
  board,
  viewerId,
}: {
  board: LeaderboardResponse;
  viewerId: number | null;
}) {
  const viewerListed = board.entries.some((entry) => entry.userId === viewerId);
  return (
    <table className="w-full text-left text-ui-sm">
      <caption className="sr-only">Tic-Tac-Toe leaderboard</caption>
      <thead>
        <tr className="border-b border-ui-border text-ui-muted">
          <th scope="col" className="py-ui-2">
            Rank
          </th>
          <th scope="col">Player</th>
          <th scope="col">Wins</th>
          <th scope="col">Losses</th>
          <th scope="col">Draws</th>
          <th scope="col">Games</th>
        </tr>
      </thead>
      <tbody>
        {board.entries.map((entry) => (
          <EntryRow
            key={entry.userId}
            entry={entry}
            highlighted={entry.userId === viewerId}
          />
        ))}
        {!viewerListed && board.me && (
          <>
            <tr aria-hidden="true">
              <td colSpan={6} className="py-ui-1 text-center text-ui-muted">
                …
              </td>
            </tr>
            <EntryRow entry={board.me} highlighted />
          </>
        )}
      </tbody>
    </table>
  );
}

function EntryRow({
  entry,
  highlighted,
}: {
  entry: LeaderboardEntry;
  highlighted: boolean;
}) {
  return (
    <tr
      aria-current={highlighted ? 'true' : undefined}
      className={`border-b border-ui-border ${highlighted ? 'bg-ui-primary/20 font-bold' : ''}`}
    >
      <td className="py-ui-2">{entry.rank}</td>
      <td>{entry.displayName}</td>
      <td>{entry.wins}</td>
      <td>{entry.losses}</td>
      <td>{entry.draws}</td>
      <td>{entry.gamesPlayed}</td>
    </tr>
  );
}
