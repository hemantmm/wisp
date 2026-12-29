export function createChatConnection({ url, onOpen, onMessage, onClose, shouldReconnect, onReconnectScheduled }) {
  let socket;
  let heartbeatTimer;
  let reconnectTimer;
  let reconnectAttempt = 0;

  function isOpen() {
    return socket?.readyState === WebSocket.OPEN;
  }

  function isClosed() {
    return !socket || socket.readyState === WebSocket.CLOSED;
  }

  function send(payload) {
    if (isOpen()) socket.send(JSON.stringify(payload));
  }

  function stopTimers() {
    clearInterval(heartbeatTimer);
    clearTimeout(reconnectTimer);
    reconnectTimer = undefined;
  }

  function connect() {
    if (isOpen() || socket?.readyState === WebSocket.CONNECTING) return;
    stopTimers();
    const current = new WebSocket(url);
    socket = current;

    current.addEventListener("open", () => {
      if (current !== socket) return;
      reconnectAttempt = 0;
      heartbeatTimer = setInterval(() => send({ type: "ping" }), 2000);
      onOpen();
    });
    current.addEventListener("message", (event) => {
      if (current !== socket) return;
      let payload;
      try {
        payload = JSON.parse(event.data);
      } catch {
        return;
      }
      if (payload && typeof payload === "object") onMessage(payload);
    });
    current.addEventListener("close", () => {
      if (current !== socket) return;
      stopTimers();
      onClose();
      if (shouldReconnect()) {
        reconnectAttempt += 1;
        const delay = Math.min(400 * reconnectAttempt, 4000);
        reconnectTimer = setTimeout(connect, delay);
        onReconnectScheduled();
      }
    });
  }

  function close() {
    if (isOpen() || socket?.readyState === WebSocket.CONNECTING) socket.close();
  }

  return { connect, close, send, isOpen, isClosed, stopTimers };
}
