import { useEffect, useRef, useState } from "react";
import { subscribeEventStream } from "../api/eventStream";
import { getToken } from "../utils/storage";

export interface UseSseChannelOptions<T> {
  // JSON 이벤트 수신 콜백. connect 핑 등 JSON이 아닌 메시지는 자동으로 걸러진다.
  onEvent?: (data: T) => void;
  // false면 구독하지 않는다(예: 초기 로딩/에러 상태, 로그인 전).
  enabled?: boolean;
  // 수신 payload가 유효한 이벤트인지 검증. false 반환 시 무시한다.
  validate?: (data: unknown) => boolean;
}

export interface UseSseChannelReturn {
  // SSE 연결 상태(라이브 표시/폴백 UI 용)
  connected: boolean;
}

// 관리자 실시간 이벤트 스트림(/admin/stream/{channel})을 구독하는 범용 SSE 훅.
//
// - 연결이 끊기면 자동으로 다시 연결하고, 토큰은 Authorization 헤더로만 보낸다(eventStream.ts).
// - onEvent/validate 콜백은 ref로 유지되어, 콜백이 매 렌더 새로 만들어져도
//   불필요한 재구독(연결 재수립)이 발생하지 않는다.
export function useSseChannel<T = unknown>(
  channel: string,
  { onEvent, enabled = true, validate }: UseSseChannelOptions<T> = {},
): UseSseChannelReturn {
  const [connected, setConnected] = useState(false);

  const onEventRef = useRef(onEvent);
  const validateRef = useRef(validate);
  onEventRef.current = onEvent;
  validateRef.current = validate;

  useEffect(() => {
    if (!enabled || !getToken()) return;

    return subscribeEventStream(`/admin/stream/${channel}`, {
      onConnectedChange: setConnected,
      onMessage: (message) => {
        try {
          const data = JSON.parse(message) as T;
          if (validateRef.current && !validateRef.current(data)) return;
          onEventRef.current?.(data);
        } catch {
          // JSON이 아닌 메시지는 무시
        }
      },
    });
  }, [channel, enabled]);

  return { connected };
}
