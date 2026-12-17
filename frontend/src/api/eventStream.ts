import { getToken } from "../utils/storage";
import { refreshAccessTokenOnce } from "./api";

const apiBaseUrl = import.meta.env.VITE_API_BASE_URL || "http://localhost:8081";

const BASE_RETRY_DELAY = 1000;
const MAX_RETRY_DELAY = 15000;

interface EventStreamHandlers {
  // 이름 없는(message) 이벤트의 data. connect 핑처럼 이름이 있는 이벤트는 전달하지 않는다.
  onMessage: (data: string) => void;
  onConnectedChange?: (connected: boolean) => void;
}

// SSE 본문을 읽어 이벤트 단위로 전달한다. 스트림이 끝나면 반환한다.
const readEvents = async (
  body: ReadableStream<Uint8Array>,
  onMessage: (data: string) => void,
): Promise<void> => {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  let eventName = "";
  let dataLines: string[] = [];

  for (;;) {
    const { done, value } = await reader.read();
    if (done) return;
    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split("\n");
    buffer = lines.pop() ?? "";

    for (const rawLine of lines) {
      const line = rawLine.endsWith("\r") ? rawLine.slice(0, -1) : rawLine;
      if (line === "") {
        if (dataLines.length > 0 && (eventName === "" || eventName === "message")) {
          onMessage(dataLines.join("\n"));
        }
        eventName = "";
        dataLines = [];
      } else if (line.startsWith("data:")) {
        dataLines.push(line.slice(5).replace(/^ /, ""));
      } else if (line.startsWith("event:")) {
        eventName = line.slice(6).trim();
      }
    }
  }
};

// 서버 실시간 스트림(SSE)을 구독하고, 구독을 끝내는 함수를 반환한다.
//
// EventSource는 헤더를 실을 수 없어 토큰을 주소에 넣어야 하고, 주소는 프록시·접속 로그에 남는다.
// 그래서 fetch로 스트림을 읽어 토큰을 Authorization 헤더로만 보낸다.
// 연결이 끊기면 지수 백오프(1s → 2s → 4s … 최대 15s)로 다시 연결하고, 토큰이 만료됐으면 갱신한다.
export const subscribeEventStream = (
  path: string,
  { onMessage, onConnectedChange }: EventStreamHandlers,
): (() => void) => {
  const controller = new AbortController();
  const { signal } = controller;
  let retryTimer: number | undefined;
  let retryAttempt = 0;

  const open = () =>
    fetch(`${apiBaseUrl}${path}`, {
      headers: { Accept: "text/event-stream", Authorization: `Bearer ${getToken()}` },
      cache: "no-store",
      signal,
    });

  const connect = async () => {
    try {
      let response = await open();
      if (response.status === 401) {
        await refreshAccessTokenOnce();
        response = await open();
      }
      // 로그인이 끝났거나 권한이 없으면 다시 시도해도 같은 결과이므로 멈춘다.
      if (response.status === 401 || response.status === 403) return;
      if (response.ok && response.body) {
        retryAttempt = 0;
        onConnectedChange?.(true);
        await readEvents(response.body, onMessage);
      }
    } catch {
      // 네트워크 단절·구독 종료·토큰 갱신 실패. 아래에서 다시 연결할지 정한다.
    }
    if (signal.aborted) return;
    onConnectedChange?.(false);
    if (!getToken()) return;
    const delay = Math.min(BASE_RETRY_DELAY * 2 ** retryAttempt, MAX_RETRY_DELAY);
    retryAttempt += 1;
    retryTimer = window.setTimeout(connect, delay);
  };

  void connect();

  return () => {
    controller.abort();
    window.clearTimeout(retryTimer);
  };
};
