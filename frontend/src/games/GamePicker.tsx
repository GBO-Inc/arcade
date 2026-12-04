import { listGames } from './boardRegistry';
import type { GameType } from './matchTypes';

interface GamePickerProps {
  selectedGameId?: GameType;
  onSelect?: (gameId: GameType) => void;
}

function playerRange(minPlayers: number, maxPlayers: number) {
  return minPlayers === maxPlayers
    ? `${minPlayers} players`
    : `${minPlayers}–${maxPlayers} players`;
}

export function GamePicker({ selectedGameId, onSelect }: GamePickerProps) {
  const registeredGames = listGames();

  if (onSelect) {
    return (
      <fieldset className="space-y-ui-2">
        <legend className="text-ui-sm font-medium text-ui-text">
          Choose a game
        </legend>
        {registeredGames.map((game) => (
          <label
            key={game.id}
            className="flex cursor-pointer items-start gap-ui-3 rounded-ui-md border border-ui-border p-ui-3"
          >
            <input
              type="radio"
              name="gameType"
              value={game.id}
              aria-label={game.displayName}
              checked={selectedGameId === game.id}
              onChange={() => onSelect(game.id)}
            />
            {game.icon}
            <span className="space-y-ui-1">
              <span className="block font-medium">{game.displayName}</span>
              <span className="block text-ui-sm text-ui-muted">
                {game.rulesSummary}
              </span>
              <span className="block text-ui-sm text-ui-muted">
                {playerRange(game.minPlayers, game.maxPlayers)}
              </span>
            </span>
          </label>
        ))}
      </fieldset>
    );
  }

  return (
    <section aria-label="Available games" className="space-y-ui-3">
      <h2 className="text-ui-lg font-semibold">Available games</h2>
      <ul className="grid gap-ui-3 sm:grid-cols-2 lg:grid-cols-3">
        {registeredGames.map((game) => (
          <li
            key={game.id}
            className="flex items-start gap-ui-3 rounded-ui-lg border border-ui-border bg-ui-surface p-ui-4"
          >
            {game.icon}
            <div className="space-y-ui-1">
              <h3 className="font-semibold">{game.displayName}</h3>
              <p className="text-ui-sm text-ui-muted">{game.rulesSummary}</p>
              <p className="text-ui-sm text-ui-muted">
                {playerRange(game.minPlayers, game.maxPlayers)}
              </p>
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
