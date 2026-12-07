import type { MatchFinalResult } from '../../games/matchTypes';
import type { RematchState } from '../../hooks/useMatch';
import { Button, Dialog } from '../ui';

function title(result: MatchFinalResult, myPlayerId: string) {
  switch (result.outcome) {
    case 'DRAW':
      return 'Draw';
    case 'ABANDONED':
      return 'Match abandoned';
    case 'WIN':
      return result.winnerId === myPlayerId ? 'You won' : 'You lost';
  }
}

export function ResultDialog({
  result,
  myPlayerId,
  onBackToLobby,
  rematch,
  onRematch,
  onAcceptRematch,
  onDeclineRematch,
}: {
  result: MatchFinalResult;
  myPlayerId: string;
  onBackToLobby: () => void;
  rematch: RematchState;
  onRematch: () => void;
  onAcceptRematch: () => void;
  onDeclineRematch: () => void;
}) {
  return (
    <Dialog open title={title(result, myPlayerId)} onClose={onBackToLobby}>
      <p className="mb-ui-6 text-ui-muted">{result.reason}</p>
      {rematch.status === 'incoming_request' ? (
        <div className="space-y-ui-3">
          <p>Another player wants a rematch.</p>
          <div className="flex gap-ui-2">
            <Button onClick={onAcceptRematch}>Accept</Button>
            <Button variant="secondary" onClick={onDeclineRematch}>
              Decline
            </Button>
          </div>
        </div>
      ) : (
        <>
          {rematch.status === 'requested_by_me' && (
            <p className="mb-ui-4 text-ui-muted">
              Waiting for your opponent to answer…
            </p>
          )}
          {rematch.message && (
            <p role="status" className="mb-ui-4 text-ui-muted">
              {rematch.message}
            </p>
          )}
          <div className="flex gap-ui-2">
            <Button
              onClick={onRematch}
              disabled={rematch.status === 'requested_by_me'}
            >
              Rematch
            </Button>
            <Button variant="secondary" onClick={onBackToLobby}>
              Back to lobby
            </Button>
          </div>
        </>
      )}
    </Dialog>
  );
}
