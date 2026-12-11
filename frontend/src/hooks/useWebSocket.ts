import { useEffect, useRef, useState } from 'react';
import type { WebSocketPrice } from '@/types';

export function useWebSocket(enabled = true) {
  const [prices, setPrices] = useState<Record<string, WebSocketPrice>>({});
  const [connected, setConnected] = useState(false);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const clientRef = useRef<any>(null);

  useEffect(() => {
    if (!enabled) return;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    let stompClient: any = null;

    let disposed = false;
    const connect = async () => {
      try {
        const { Client } = await import('@stomp/stompjs');
        const SockJS = (await import('sockjs-client')).default;

        if (disposed) return;
        stompClient = new Client({
          webSocketFactory: () => new SockJS('/ws'),
          reconnectDelay: 5000,
          onConnect: () => {
            setConnected(true);
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
            stompClient.subscribe('/topic/prices', (msg: any) => {
              try {
                const tick = JSON.parse(msg.body as string);
                tick.timestamp ??= tick.time;
                if (typeof tick.symbol !== 'string' || !Number.isFinite(tick.price)
                    || !Number.isFinite(Date.parse(tick.timestamp))) return;
                setPrices((prev) => ({ ...prev, [tick.symbol]: tick }));
              } catch (e) { console.error('Failed to parse price message:', e); }
            });
            // eslint-disable-next-line @typescript-eslint/no-explicit-any
            stompClient.subscribe('/topic/agents', (msg: any) => {
              try {
                const status = JSON.parse(msg.body);
                window.dispatchEvent(new CustomEvent('agent:status', { detail: status }));
              } catch (e) { console.error('Failed to parse agent message:', e); }
            });
          },
          onWebSocketClose: () => setConnected(false),
          onDisconnect: () => setConnected(false),
          onStompError: () => setConnected(false),
        });

        stompClient.activate();
        clientRef.current = stompClient;
      } catch (e) {
        console.error('WebSocket libraries not available:', e);
      }
    };

    connect();
    return () => {
      disposed = true;
      if (stompClient) stompClient.deactivate();
    };
  }, [enabled]);

  return { prices, connected };
}
