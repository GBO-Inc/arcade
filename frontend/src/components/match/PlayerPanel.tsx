import { colourName, type Profile } from '../../api/profile';
import { Card } from '../ui';
import { playerName } from './playerName';

const NO_COLOUR = '#9CA3AF';

export function PlayerPanel({
  playerId,
  profile,
  isMe,
  isTurn,
  isConnected = true,
}: {
  playerId: string;
  profile?: Profile;
  isMe: boolean;
  isTurn: boolean;
  isConnected?: boolean;
}) {
  const name = playerName(playerId, profile);
  const showDisconnected = !isMe && !isConnected;

  return (
    <Card
      role="group"
      aria-label={name}
      className={`flex items-center gap-ui-3 ${isTurn ? 'ring-2 ring-ui-primary-focus' : ''}`}
    >
      <span
        aria-hidden="true"
        className="size-ui-8 shrink-0 rounded-full"
        style={{ backgroundColor: profile?.avatarColour ?? NO_COLOUR }}
      />
      <div>
        <p className="font-semibold">
          {name}
          {isMe && (
            <span className="ml-ui-2 text-ui-sm text-ui-muted">you</span>
          )}
        </p>
        <p className="text-ui-sm text-ui-muted">
          {colourName(profile?.avatarColour)}
        </p>
        {showDisconnected && (
          <p className="text-ui-sm font-medium text-ui-danger">
            disconnected
          </p>
        )}
      </div>
    </Card>
  );
}