// UTF-8 characters and event boundaries can both span network chunks.
export async function readDialogue(stream, receive) {
  const reader = stream.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = '';
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) throw new Error('回复中断，请重试。');
      buffer += value;
      let end;
      while ((end = buffer.indexOf('\n')) !== -1) {
        const line = buffer.slice(0, end);
        buffer = buffer.slice(end + 1);
        if (!line.trim()) continue;
        const { type, data } = JSON.parse(line);
        if (type === 'reply') return data;
        if (type === 'error') throw new Error(data);
        if (type === 'step' || type === 'delta') receive(type, data);
      }
    }
  } finally {
    await reader.cancel().catch(() => {});
  }
}

export async function dialogue(message, signal, receive) {
  const response = await fetch('/api/agent/messages/stream', {
    method: 'POST', signal, body: JSON.stringify(message),
    headers: { 'Content-Type': 'application/json', Accept: 'application/x-ndjson, application/json' }
  });
  if (!response.ok) {
    const error = await response.json().catch(() => null);
    throw new Error(error?.message || '对话服务暂不可用');
  }
  return readDialogue(response.body, receive);
}
