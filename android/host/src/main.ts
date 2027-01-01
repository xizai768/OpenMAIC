import { Nodejs } from '@capawesome/capacitor-nodejs';
import './style.css';

const status = document.querySelector<HTMLElement>('#status')!;
const details = document.querySelector<HTMLElement>('#details')!;

function show(label: string, value?: unknown) {
  status.textContent = label;
  if (value !== undefined) details.textContent = JSON.stringify(value, null, 2);
}

await Nodejs.addListener('message', (event) => {
  if (event.eventName === 'openmaic-node-status') {
    const payload = event.args?.[0] as Record<string, unknown> | undefined;
    if (payload?.state === 'ready') {
      show('内嵌 Node.js 已启动，Loopback HTTP 服务正常。', payload);
    } else if (payload?.state === 'error') {
      show('Node.js 启动失败。', payload);
    } else {
      show('正在初始化 Node.js 服务…', payload);
    }
  }
});

await Nodejs.addListener('ready', () => {
  show('Node.js Bridge 已就绪，等待本地服务启动…');
});

try {
  const state = await Nodejs.isReady();
  if (state.ready) {
    show('Node.js Bridge 已就绪，正在读取服务状态…');
    await Nodejs.send({ eventName: 'openmaic-get-status' });
  }
} catch (error) {
  show('无法连接内嵌 Node.js。', { error: String(error) });
}

window.setTimeout(() => {
  if (details.textContent === 'Node.js runtime: pending') {
    show('启动超时：尚未收到 Node.js 服务就绪消息。');
  }
}, 20_000);
