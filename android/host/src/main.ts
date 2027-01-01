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
    if (payload?.state === 'web-ready' && typeof payload.url === 'string') {
      show('OpenMAIC 服务已就绪，正在打开应用…', payload);
      if (payload.url === 'http://127.0.0.1:3000') window.location.replace(payload.url);
    } else if (payload?.state === 'error') {
      show('OpenMAIC 启动失败。', payload);
    } else if (payload?.state === 'runtime-ready') {
      show('本地数据库和 OpenMAIC Runtime 已就绪，正在启动网页服务…', payload);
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
