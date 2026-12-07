import { useEffect, useRef, useState } from 'react';
import { ApiError } from '../api/client';
import { getMatch } from '../api/matches';
import type { RematchEvent } from '../contract';
import {
  isErrorMessage,
  isFinalResult,
  isMatchState,
  isMoveEvent,
  type MatchFinalResult,
  type MatchState,
} from '../games/matchTypes';
import { useSocket } from './socket';

export type MatchLoad =
  | { phase: 'loading' }
  | { phase: 'failed'; notFound: boolean; message: string }
  | { phase: 'ready'; match: MatchState };

export interface ServerError {
  id: number;
  message: string;
}

export type RematchStatus =
  | 'idle'
  | 'requested_by_me'
  | 'incoming_request'
  | 'declined'
  | 'cancelled'
  | 'timed_out'
  | 'error';

export interface RematchState {
  status: RematchStatus;
  requesterId: string | null;
  newMatchId: string | null;
  message: string | null;
}

function isRematchEvent(body: unknown): body is RematchEvent {
  if (typeof body !== 'object' || body === null || !('type' in body)) {
    return false;
  }
  const type = body.type;
  return (
    type === 'REMATCH_REQUESTED' ||
    type === 'REMATCH_DECLINED' ||
    type === 'REMATCH_CANCELLED' ||
    type === 'REMATCH_TIMED_OUT' ||
    type === 'REMATCH_STARTED'
  );
}

function describeFailure(error: unknown): MatchLoad {
  if (error instanceof ApiError && error.status === 404) {
    return { phase: 'failed', notFound: true, message: 'Match not found' };
  }
  if (error instanceof ApiError && error.status === 403) {
    return { phase: 'failed', notFound: false, message: error.message };
  }
  const reason = error instanceof Error ? `: ${error.message}` : '';
  return {
    phase: 'failed',
    notFound: false,
    message: `Could not load the match${reason}`,
  };
}

/**
 * Never goes back to an older state, e.g. the snapshot sent on subscribing after a move event.
 * Only who is connected is taken from an older snapshot, because that can change without a move.
 */
function mergeMatchState(
  current: MatchState,
  incoming: MatchState,
): MatchState {
  if (incoming.moveCount >= current.moveCount) {
    return incoming;
  }
  return {
    ...current,
    connectedPlayers: incoming.connectedPlayers ?? current.connectedPlayers,
  };
}

/**
 * Loads a match, then follows it on its topic. The page only shows what the server sent, so
 * there is no optimistic update. The topic is joined after the load so a player who is not in
 * the match never subscribes to it.
 */
export function useMatch(matchId: string) {
  const { subscribe, send } = useSocket();
  const [load, setLoad] = useState<MatchLoad>({ phase: 'loading' });
  const [result, setResult] = useState<MatchFinalResult | null>(null);
  const [lastMove, setLastMove] = useState<unknown>(null);
  const [serverError, setServerError] = useState<ServerError | null>(null);
  const [rematch, setRematch] = useState<RematchState>({
    status: 'idle',
    requesterId: null,
    newMatchId: null,
    message: null,
  });
  const rematchActive = useRef(false);
  const isReady = load.phase === 'ready';

  useEffect(() => {
    let active = true;
    getMatch(matchId)
      .then((match) => {
        if (!isMatchState(match)) {
          throw new Error('unexpected answer from the server');
        }
        if (active) {
          setLoad({ phase: 'ready', match });
        }
      })
      .catch((error: unknown) => {
        if (active) {
          setLoad(describeFailure(error));
        }
      });
    return () => {
      active = false;
    };
  }, [matchId]);

  useEffect(() => {
    if (!isReady) {
      return;
    }
    const applyState = (incoming: MatchState) =>
      setLoad((current) =>
        current.phase === 'ready'
          ? { phase: 'ready', match: mergeMatchState(current.match, incoming) }
          : current,
      );
    const stopTopic = subscribe(`/topic/matches/${matchId}`, (body) => {
      if (isFinalResult(body)) {
        setResult(body);
      } else if (isMoveEvent(body)) {
        applyState(body.match);
        setLastMove(body.move);
      } else if (isMatchState(body)) {
        applyState(body);
      }
    });
    const stopErrors = subscribe('/user/queue/errors', (body) => {
      if (isErrorMessage(body) && body.matchId === matchId) {
        setServerError((previous) => ({
          id: (previous?.id ?? 0) + 1,
          message: body.message,
        }));
      }
    });
    return () => {
      stopTopic();
      stopErrors();
    };
  }, [isReady, matchId, subscribe]);

  useEffect(() => {
    const stopRematch = subscribe('/user/queue/rematch', (body) => {
      if (!isRematchEvent(body)) {
        return;
      }
      if (
        body.type === 'REMATCH_REQUESTED' ||
        body.type === 'REMATCH_DECLINED' ||
        body.type === 'REMATCH_CANCELLED' ||
        body.type === 'REMATCH_TIMED_OUT'
      ) {
        if (body.matchId !== matchId) {
          return;
        }
      } else if (body.oldMatchId !== matchId) {
        return;
      }

      switch (body.type) {
        case 'REMATCH_REQUESTED':
          rematchActive.current = true;
          setRematch({
            status: 'incoming_request',
            requesterId: body.requesterId,
            newMatchId: null,
            message: null,
          });
          break;
        case 'REMATCH_DECLINED':
          rematchActive.current = false;
          setRematch({
            status: 'declined',
            requesterId: null,
            newMatchId: null,
            message: 'Your opponent declined the rematch.',
          });
          break;
        case 'REMATCH_CANCELLED':
          rematchActive.current = false;
          setRematch({
            status: 'cancelled',
            requesterId: null,
            newMatchId: null,
            message:
              body.reason === 'LEFT'
                ? 'Your opponent left the match.'
                : 'The rematch request was cancelled.',
          });
          break;
        case 'REMATCH_TIMED_OUT':
          rematchActive.current = false;
          setRematch({
            status: 'timed_out',
            requesterId: null,
            newMatchId: null,
            message: 'Your opponent did not answer within 30 seconds.',
          });
          break;
        case 'REMATCH_STARTED':
          rematchActive.current = false;
          setRematch({
            status: 'idle',
            requesterId: null,
            newMatchId: body.newMatchId,
            message: null,
          });
          break;
      }
    });
    return () => {
      if (rematchActive.current) {
        send(`/app/match/${matchId}/rematch/cancel`, {});
      }
      rematchActive.current = false;
      stopRematch();
    };
  }, [matchId, subscribe, send]);

  const action = (destination: string, nextStatus: RematchStatus) => {
    if (!send(destination, {})) {
      rematchActive.current = false;
      setRematch({
        status: 'error',
        requesterId: null,
        newMatchId: null,
        message: 'Rematch action could not be sent.',
      });
      return;
    }
    rematchActive.current =
      nextStatus === 'requested_by_me' || nextStatus === 'incoming_request';
    setRematch((previous) => ({ ...previous, status: nextStatus }));
  };

  return {
    load,
    result,
    lastMove,
    serverError,
    clearServerError: () => setServerError(null),
    rematch,
    requestRematch: () =>
      action(`/app/match/${matchId}/rematch/request`, 'requested_by_me'),
    acceptRematch: () =>
      action(`/app/match/${matchId}/rematch/accept`, 'incoming_request'),
    declineRematch: () =>
      action(`/app/match/${matchId}/rematch/decline`, 'idle'),
    cancelRematch: () => {
      action(`/app/match/${matchId}/rematch/cancel`, 'idle');
    },
  };
}
