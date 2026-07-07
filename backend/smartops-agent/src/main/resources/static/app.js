// Page-level state.
// Each block represents one user question and the streaming steps/answer for that turn.
const state = {
  token: localStorage.getItem('smartops_token') || '',
  user: readJson('smartops_user', null),
  conversationId: localStorage.getItem('smartops_conversation_id') || '',
  runId: localStorage.getItem('smartops_run_id') || '',
  runStatus: 'IDLE',
  resumable: false,
  lastEventId: Number(localStorage.getItem('smartops_last_event_id') || 0),
  currentRunController: null,
  activeRunBlockId: '',
  answerBuffer: '',
  clarificationCandidates: [],
  elapsedStartedAt: null,
  elapsedTimer: null,
  blocks: [],
  sessions: []
};

const dom = {
  loginForm: document.getElementById('loginForm'),
  usernameInput: document.getElementById('usernameInput'),
  passwordInput: document.getElementById('passwordInput'),
  logoutBtn: document.getElementById('logoutBtn'),
  userCard: document.getElementById('userCard'),
  chatForm: document.getElementById('chatForm'),
  messageInput: document.getElementById('messageInput'),
  sendBtn: document.getElementById('sendBtn'),
  cancelBtn: document.getElementById('cancelBtn'),
  reconnectBtn: document.getElementById('reconnectBtn'),
  resumeBtn: document.getElementById('resumeBtn'),
  clearBtn: document.getElementById('clearBtn'),
  conversationList: document.getElementById('conversationList'),
  newConversationBtn: document.getElementById('newConversationBtn'),
  newConversationCheckbox: document.getElementById('newConversationCheckbox'),
  statusHint: document.getElementById('statusHint'),
  messagesContainer: document.getElementById('messagesContainer'),
  clarificationBar: document.getElementById('clarificationBar'),
  clarificationCandidates: document.getElementById('clarificationCandidates'),
  conversationIdValue: document.getElementById('conversationIdValue'),
  runIdValue: document.getElementById('runIdValue'),
  runStatusValue: document.getElementById('runStatusValue'),
  lastEventIdValue: document.getElementById('lastEventIdValue'),
  elapsedBadge: document.getElementById('elapsedBadge')
};

bootstrap();

function bootstrap() {
  bindEvents();
  renderUserCard();
  renderMeta();
  renderBlocks();
  renderSessions();
  updateAuthState();
  updateRunState('IDLE', '请先登录，然后开始对话。');
  // 已有登录态（刷新页面）时加载历史会话列表
  if (state.token && state.user) loadSessions();
}

function bindEvents() {
  dom.loginForm.addEventListener('submit', onLoginSubmit);
  dom.logoutBtn.addEventListener('click', logout);
  dom.chatForm.addEventListener('submit', onChatSubmit);
  dom.cancelBtn.addEventListener('click', onCancelRun);
  dom.reconnectBtn.addEventListener('click', () => reconnectStream(true));
  dom.resumeBtn.addEventListener('click', () => resumeStream());
  dom.clearBtn.addEventListener('click', clearConversationView);
  dom.newConversationBtn.addEventListener('click', startNewConversation);
  // 会话列表用事件委托：点列表项切换会话，点删除按钮软删除
  dom.conversationList.addEventListener('click', onConversationListClick);
}

function onConversationListClick(event) {
  const item = event.target.closest('.conversation-item');
  if (!item) return;
  const sessionId = item.dataset.sessionId;
  if (event.target.closest('.conv-delete')) {
    event.stopPropagation();
    deleteConversation(sessionId);
    return;
  }
  switchConversation(sessionId);
}

async function onLoginSubmit(event) {
  event.preventDefault();
  const username = dom.usernameInput.value.trim();
  const password = dom.passwordInput.value;
  if (!username || !password) return;

  setButtonLoading(dom.loginForm.querySelector('button[type="submit"]'), true, '登录中...');
  try {
    const response = await fetchJson('/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password })
    }, false);
    const data = unwrapApiResponse(response);

    state.token = data.accessToken || '';
    state.user = {
      userId: data.userId,
      username: data.username,
      realName: data.realName,
      department: data.department,
      roles: data.roles || [],
      permissions: data.permissions || []
    };

    localStorage.setItem('smartops_token', state.token);
    localStorage.setItem('smartops_user', JSON.stringify(state.user));
    dom.passwordInput.value = '';
    renderUserCard();
    updateAuthState();
    updateRunState('IDLE', '登录成功，可以开始提问。');
    showToast('登录成功');
    loadSessions();
  } catch (error) {
    handleApiError(error, '登录失败');
  } finally {
    setButtonLoading(dom.loginForm.querySelector('button[type="submit"]'), false, '登录');
  }
}

function logout() {
  abortCurrentRun();
  state.token = '';
  state.user = null;
  state.runId = '';
  state.conversationId = '';
  state.lastEventId = 0;
  state.runStatus = 'IDLE';
  state.answerBuffer = '';
  state.activeRunBlockId = '';
  state.sessions = [];
  hideClarification();
  stopElapsedTimer();

  localStorage.removeItem('smartops_token');
  localStorage.removeItem('smartops_user');
  localStorage.removeItem('smartops_run_id');
  localStorage.removeItem('smartops_conversation_id');
  localStorage.removeItem('smartops_last_event_id');

  renderUserCard();
  renderMeta();
  renderSessions();
  updateAuthState();
  updateRunState('IDLE', '你已退出登录。');
}

async function onChatSubmit(event) {
  event.preventDefault();
  if (!state.token) {
    showToast('请先登录', 'error');
    return;
  }

  const message = dom.messageInput.value.trim();
  if (!message) return;

  if (dom.newConversationCheckbox.checked) {
    resetConversationState();
  }

  hideClarification();
  state.answerBuffer = '';
  state.activeRunBlockId = createRunBlock(message);
  dom.messageInput.value = '';

  const payload = {
    message,
    conversationId: state.conversationId || undefined
  };

  await startStream(payload, false);
}

async function onCancelRun() {
  if (!state.runId || !state.token) return;
  try {
    const response = await fetchJson(`/api/agent/chat/stream/${encodeURIComponent(state.runId)}/cancel`, {
      method: 'POST'
    });
    unwrapApiResponse(response);
    updateRunState('CANCELLED', '已请求取消当前运行。');
    showToast('已发送取消请求');
  } catch (error) {
    handleApiError(error, '取消失败');
  }
}

function createRunBlock(userMessage) {
  const id = `run-block-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  state.blocks.push({
    id,
    userMessage,
    assistantMessage: '',
    sources: [],
    steps: [],
    stepMap: {},
    status: 'RUNNING',
    runId: '',
    conversationId: '',
    createdAt: Date.now()
  });
  renderBlocks();
  return id;
}

function getActiveRunBlock() {
  return state.blocks.find(block => block.id === state.activeRunBlockId) || null;
}

// Start a new streaming request or reconnect to an existing one.
async function startStream(payload, isReconnect) {
  abortCurrentRun();
  // 新一轮/重连开始，先清掉上次的续跑标记（重连若重放到 error 事件会重新置位）
  state.resumable = false;
  const controller = new AbortController();
  state.currentRunController = controller;
  updateRunState('RUNNING', isReconnect ? '正在重连流式会话...' : '正在发起流式对话...');
  startElapsedTimer();
  syncControls();

  try {
    const response = await fetch(
      isReconnect
        ? `/api/agent/chat/stream/${encodeURIComponent(state.runId)}${state.lastEventId ? `?afterEventId=${state.lastEventId}` : ''}`
        : '/api/agent/chat/stream',
      {
        method: isReconnect ? 'GET' : 'POST',
        headers: buildStreamHeaders(isReconnect),
        body: isReconnect ? undefined : JSON.stringify(payload),
        signal: controller.signal
      }
    );

    if (!response.ok) {
      throw await buildHttpError(response);
    }
    if (!response.body) {
      throw new Error('浏览器不支持流式读取');
    }

    await consumeSseStream(response.body, controller.signal);
  } catch (error) {
    if (controller.signal.aborted) return;
    if (error?.status === 401 || error?.code === 'UNAUTHORIZED') logout();
    handleStreamFailure(error, isReconnect);
  } finally {
    if (state.currentRunController === controller) {
      state.currentRunController = null;
      syncControls();
    }
  }
}

function buildStreamHeaders(isReconnect) {
  const headers = {
    Accept: 'text/event-stream',
    Authorization: `Bearer ${state.token}`
  };
  if (!isReconnect) headers['Content-Type'] = 'application/json';
  if (isReconnect && state.lastEventId) headers['Last-Event-ID'] = String(state.lastEventId);
  return headers;
}

// Consume SSE payloads incrementally.
// Spring may separate events with either \n\n or \r\n\r\n, so the parser supports both.
async function consumeSseStream(stream, signal) {
  const reader = stream.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  while (true) {
    const { value, done } = await reader.read();
    if (signal.aborted) return;

    if (done) {
      buffer += decoder.decode();
      flushSseBuffer();
      break;
    }

    buffer += decoder.decode(value, { stream: true });
    flushSseBuffer();
  }

  function flushSseBuffer() {
    let match;
    while ((match = buffer.match(/\r?\n\r?\n/)) !== null) {
      const boundaryIndex = match.index;
      const separatorLength = match[0].length;
      const chunk = buffer.slice(0, boundaryIndex);
      buffer = buffer.slice(boundaryIndex + separatorLength);
      const event = parseSseEvent(chunk);
      if (event) handleStreamEvent(event);
    }
  }
}

function parseSseEvent(chunk) {
  const lines = chunk.split(/\r?\n/);
  const event = { event: 'message', id: '', data: '' };

  for (const line of lines) {
    if (!line || line.startsWith(':')) continue;
    if (line.startsWith('event:')) event.event = line.slice(6).trim();
    else if (line.startsWith('id:')) event.id = line.slice(3).trim();
    else if (line.startsWith('data:')) event.data += `${line.slice(5).trim()}\n`;
  }

  if (!event.data.trim()) return null;

  try {
    event.payload = JSON.parse(event.data.trim());
    return event;
  } catch {
    return null;
  }
}

// Map backend stream events onto the active run block.
function handleStreamEvent(sse) {
  const event = sse.payload;
  const block = getActiveRunBlock();

  if (event.eventId != null) {
    state.lastEventId = Number(event.eventId);
    localStorage.setItem('smartops_last_event_id', String(state.lastEventId));
  }
  if (event.runId) {
    state.runId = event.runId;
    localStorage.setItem('smartops_run_id', state.runId);
  }
  if (event.conversationId) {
    state.conversationId = event.conversationId;
    localStorage.setItem('smartops_conversation_id', state.conversationId);
  }
  if (block) {
    block.runId = state.runId || block.runId;
    block.conversationId = state.conversationId || block.conversationId;
  }

  renderMeta();

  switch (event.eventType) {
    case 'run_started':
      updateRunState('RUNNING', event.message || '会话已开始，正在处理...');
      break;
    case 'step':
      mergeStepIntoActiveBlock(event);
      handleStepSideEffects(event);
      break;
    case 'answer_delta':
      state.answerBuffer += event.data?.delta || event.message || '';
      updateActiveAssistantMessage(state.answerBuffer);
      updateRunState('RUNNING', '正在输出回答...');
      break;
    case 'answer_completed':
      state.answerBuffer = event.data?.answer || state.answerBuffer;
      updateActiveAssistantMessage(state.answerBuffer, event.data?.sources || []);
      updateRunState('SUCCESS', '本轮对话已完成。');
      break;
    case 'run_completed':
      finishRun(event.status || 'SUCCESS');
      // 本轮结束后刷新会话列表：新会话/更新的标题冒到顶部并刷新高亮
      loadSessions();
      break;
    case 'error':
      if (block) block.status = 'FAILED';
      // 后端标记 resumable 时允许从断点续跑，展示“继续未完成”按钮
      state.resumable = event.data?.resumable === true;
      updateRunState('FAILED', event.message || '执行失败');
      stopElapsedTimer();
      renderBlocks();
      syncControls();
      showToast(event.message || '执行失败', 'error');
      break;
    default:
      break;
  }
}

function mergeStepIntoActiveBlock(event) {
  const block = getActiveRunBlock();
  if (!block) return;

  const stepId = event.stepId || `${event.eventType}-${event.eventId}`;
  const existing = block.stepMap[stepId] || {};
  const merged = {
    stepId,
    stepType: event.stepType || existing.stepType || '',
    title: event.title || existing.title || stepId,
    status: normalizeStatus(event.status || existing.status || 'RUNNING'),
    message: event.message || existing.message || '',
    costTimeMs: event.costTimeMs ?? existing.costTimeMs ?? null,
    data: event.data || existing.data || {},
    createdAt: existing.createdAt || Date.now(),
    updatedAt: Date.now()
  };

  block.stepMap[stepId] = merged;
  const index = block.steps.findIndex(item => item.stepId === stepId);
  if (index >= 0) block.steps[index] = merged;
  else block.steps.push(merged);
  renderBlocks();
}

function handleStepSideEffects(event) {
  const block = getActiveRunBlock();
  const status = normalizeStatus(event.status);
  const type = event.stepType || '';

  if (type === 'clarification' && status === 'WAITING_USER') {
    if (block) block.status = 'WAITING_USER';
    showClarification(event.data?.candidates || []);
    updateRunState('WAITING_USER', event.message || '等待你确认候选项');
    stopElapsedTimer();
    renderBlocks();
    syncControls();
    return;
  }

  if (status === 'FAILED') {
    if (block) block.status = 'FAILED';
    updateRunState('FAILED', event.message || `${event.title || '步骤'} 执行失败`);
  } else if (status === 'RUNNING') {
    updateRunState('RUNNING', event.message || `${event.title || '步骤'} 执行中...`);
  }
}

function updateActiveAssistantMessage(content, sources) {
  const block = getActiveRunBlock();
  if (!block) return;
  block.assistantMessage = content || '';
  if (sources) block.sources = sources;
  renderBlocks();
}

function finishRun(status) {
  const block = getActiveRunBlock();
  if (block) block.status = normalizeStatus(status);
  updateRunState(status, statusMessageFor(status));
  stopElapsedTimer();
  renderBlocks();
  syncControls();
}

function renderBlocks() {
  const systemCard = `
    <div class="message assistant-message system-message">
      <div class="message-role">系统</div>
      <div class="message-content">欢迎使用 SmartOps Agent。每次提问下方都会展示本轮工具步骤与最终回答。</div>
    </div>`;

  if (!state.blocks.length) {
    dom.messagesContainer.innerHTML = systemCard;
    return;
  }

  const blocksHtml = state.blocks.map(block => {
    const stepsHtml = block.steps.length
      ? block.steps.map(renderStepCard).join('')
      : '<div class="empty-state">本轮步骤还没有开始返回。</div>';

    const answerHtml = block.assistantMessage
      ? `
        <div class="message assistant-message run-assistant">
          <div class="message-role">助手</div>
          <div class="message-content">${escapeHtml(block.assistantMessage)}</div>
          ${renderSources(block.sources)}
        </div>`
      : '';

    return `
      <div class="run-block">
        <div class="message user-message">
          <div class="message-role">你</div>
          <div class="message-content">${escapeHtml(block.userMessage)}</div>
        </div>
        <div class="run-thread">
          <div class="run-header">
            <div class="run-title">执行过程</div>
            <div class="run-meta">${escapeHtml(block.status || 'RUNNING')} · ${escapeHtml(block.runId || '-')}</div>
          </div>
          <div class="run-steps">${stepsHtml}</div>
        </div>
        ${answerHtml}
      </div>`;
  }).join('');

  dom.messagesContainer.innerHTML = systemCard + blocksHtml;
  dom.messagesContainer.scrollTop = dom.messagesContainer.scrollHeight;
}

function renderStepCard(step) {
  const dataText = JSON.stringify(step.data || {}, null, 2);
  const detailsOpen = step.status === 'FAILED' || step.status === 'WAITING_USER' ? 'open' : '';
  return `
    <details class="step-item" ${detailsOpen}>
      <summary class="step-summary">
        <div class="step-title-row">
          <span class="step-title">${escapeHtml(step.title)}</span>
          <span class="step-status status-${step.status.toLowerCase()}">${escapeHtml(step.status)}</span>
        </div>
        <div>${escapeHtml(step.message || '')}</div>
        <div class="run-step-hint">${escapeHtml(step.stepType || '-')} · ${escapeHtml(formatCost(step.costTimeMs))}</div>
      </summary>
      <div class="step-body">
        <div class="step-pre">${escapeHtml(dataText)}</div>
      </div>
    </details>`;
}

function renderSources(sources) {
  if (!sources || !sources.length) return '';
  const html = sources.map(source => {
    const title = source.title || source.documentName || source.name || '来源';
    return `<span class="source-chip">${escapeHtml(title)}</span>`;
  }).join('');
  return `<div class="message-sources">${html}</div>`;
}

function showClarification(candidates) {
  state.clarificationCandidates = candidates || [];
  dom.clarificationBar.classList.remove('hidden');
  dom.clarificationCandidates.innerHTML = state.clarificationCandidates.map(candidate => {
    const label = candidate.standardName || candidate.aliasName || candidate.label || '候选项';
    return `<button type="button" class="candidate-chip" data-value="${escapeHtmlAttr(label)}">${escapeHtml(label)}</button>`;
  }).join('');

  dom.clarificationCandidates.querySelectorAll('button').forEach(button => {
    button.addEventListener('click', () => {
      dom.messageInput.value = button.dataset.value || '';
      dom.messageInput.focus();
    });
  });
}

function hideClarification() {
  state.clarificationCandidates = [];
  dom.clarificationBar.classList.add('hidden');
  dom.clarificationCandidates.innerHTML = '';
}

async function reconnectStream(manual) {
  if (!state.token || !state.runId) return;
  if (['SUCCESS', 'FAILED', 'WAITING_USER', 'CANCELLED'].includes(state.runStatus) && !manual) return;
  await startStream(null, true);
}

// 从断点续跑一次失败的 run：POST /resume，响应仍是 SSE，复用同一套消费逻辑。
async function resumeStream() {
  if (!state.token || !state.runId || !state.resumable) return;
  abortCurrentRun();
  state.resumable = false;
  const controller = new AbortController();
  state.currentRunController = controller;
  updateRunState('RUNNING', '正在从断点续跑...');
  startElapsedTimer();
  syncControls();

  try {
    const response = await fetch(
      `/api/agent/chat/stream/${encodeURIComponent(state.runId)}/resume`,
      {
        method: 'POST',
        headers: { Accept: 'text/event-stream', Authorization: `Bearer ${state.token}` },
        signal: controller.signal
      }
    );
    if (!response.ok) throw await buildHttpError(response);
    if (!response.body) throw new Error('浏览器不支持流式读取');
    await consumeSseStream(response.body, controller.signal);
  } catch (error) {
    if (controller.signal.aborted) return;
    if (error?.status === 401 || error?.code === 'UNAUTHORIZED') logout();
    // 续跑被后端拒绝（已完成/超次数/过期等）时不再提供续跑入口
    state.resumable = false;
    handleStreamFailure(error, false);
  } finally {
    if (state.currentRunController === controller) {
      state.currentRunController = null;
      syncControls();
    }
  }
}

function handleStreamFailure(error, isReconnect) {
  const message = error?.message || (isReconnect ? '流式重连失败' : '流式对话失败');
  const block = getActiveRunBlock();
  if (block && block.status === 'RUNNING') block.status = 'FAILED';
  updateRunState('FAILED', message);
  stopElapsedTimer();
  renderBlocks();
  syncControls();
  showToast(message, 'error');
}

function abortCurrentRun() {
  if (state.currentRunController) {
    state.currentRunController.abort();
    state.currentRunController = null;
  }
}

function resetConversationState() {
  state.conversationId = '';
  state.runId = '';
  state.lastEventId = 0;
  localStorage.removeItem('smartops_conversation_id');
  localStorage.removeItem('smartops_run_id');
  localStorage.removeItem('smartops_last_event_id');
  renderMeta();
}

function clearConversationView() {
  abortCurrentRun();
  stopElapsedTimer();
  state.blocks = [];
  state.activeRunBlockId = '';
  state.answerBuffer = '';
  hideClarification();
  updateRunState('IDLE', '界面已清空。');
  renderBlocks();
  syncControls();
}

// ===== 历史会话列表 / 回放 / 软删除 =====

// 拉取当前用户的会话列表并渲染。
async function loadSessions() {
  if (!state.token) return;
  try {
    const response = await fetchJson('/api/agent/sessions');
    state.sessions = unwrapApiResponse(response) || [];
    renderSessions();
  } catch (error) {
    // 列表加载失败不打断主流程，仅提示
    handleApiError(error, '加载会话列表失败');
  }
}

function renderSessions() {
  if (!dom.conversationList) return;
  if (!state.sessions.length) {
    dom.conversationList.innerHTML = '<li class="conversation-empty">暂无历史会话</li>';
    return;
  }
  dom.conversationList.innerHTML = state.sessions.map(session => {
    const active = session.sessionId === state.conversationId ? ' active' : '';
    const title = session.title || '(未命名会话)';
    return `
      <li class="conversation-item${active}" data-session-id="${escapeHtmlAttr(session.sessionId)}">
        <div class="conv-body">
          <div class="conv-title">${escapeHtml(title)}</div>
          <div class="conv-time">${escapeHtml(formatSessionTime(session.lastMessageTime))}</div>
        </div>
        <button class="conv-delete" title="删除会话" aria-label="删除会话">×</button>
      </li>`;
  }).join('');
}

// 切换到某个历史会话：拉取其历史消息并回放到聊天区。
async function switchConversation(sessionId) {
  if (!sessionId || !state.token) return;
  abortCurrentRun();
  stopElapsedTimer();
  state.conversationId = sessionId;
  state.runId = '';
  state.lastEventId = 0;
  localStorage.setItem('smartops_conversation_id', sessionId);
  localStorage.removeItem('smartops_run_id');
  localStorage.removeItem('smartops_last_event_id');
  state.blocks = [];
  state.activeRunBlockId = '';
  state.answerBuffer = '';
  hideClarification();

  try {
    const response = await fetchJson(`/api/agent/sessions/${encodeURIComponent(sessionId)}/messages`);
    const messages = unwrapApiResponse(response) || [];
    state.blocks = messagesToBlocks(messages);
  } catch (error) {
    handleApiError(error, '加载历史消息失败');
  }
  updateRunState('IDLE', '已切换到历史会话。');
  renderBlocks();
  renderMeta();
  renderSessions();
}

// 开新会话：清空 conversationId 与界面。
function startNewConversation() {
  abortCurrentRun();
  stopElapsedTimer();
  resetConversationState();
  state.blocks = [];
  state.activeRunBlockId = '';
  state.answerBuffer = '';
  hideClarification();
  updateRunState('IDLE', '已开启新会话。');
  renderBlocks();
  renderSessions();
  dom.messageInput.focus();
}

async function deleteConversation(sessionId) {
  if (!sessionId || !state.token) return;
  if (!window.confirm('确定删除该会话？')) return;
  try {
    const response = await fetchJson(`/api/agent/sessions/${encodeURIComponent(sessionId)}`, {
      method: 'DELETE'
    });
    unwrapApiResponse(response);
    showToast('会话已删除');
    // 删除的是当前会话则清屏开新会话
    if (sessionId === state.conversationId) startNewConversation();
    await loadSessions();
  } catch (error) {
    handleApiError(error, '删除会话失败');
  }
}

// 把后端返回的历史消息（USER/ASSISTANT 交替）配对成聊天 block。
function messagesToBlocks(messages) {
  const blocks = [];
  let current = null;
  for (const message of messages) {
    if (message.role === 'USER') {
      current = newHistoryBlock(message.id, message.content);
      blocks.push(current);
    } else if (message.role === 'ASSISTANT') {
      if (!current) {
        current = newHistoryBlock(message.id, '');
        blocks.push(current);
      }
      current.assistantMessage = message.content || '';
      current.sources = message.sources || [];
      current = null;
    }
  }
  return blocks;
}

function newHistoryBlock(messageId, userMessage) {
  return {
    id: `hist-${messageId}`,
    userMessage,
    assistantMessage: '',
    sources: [],
    steps: [],
    stepMap: {},
    status: 'SUCCESS',
    runId: '',
    conversationId: state.conversationId,
    createdAt: Date.now()
  };
}

// 会话时间显示：ISO 字符串转本地简短格式，无值时占位。
function formatSessionTime(iso) {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return String(iso);
  const pad = n => String(n).padStart(2, '0');
  return `${date.getMonth() + 1}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function renderUserCard() {
  if (!state.user) {
    dom.userCard.classList.add('hidden');
    dom.userCard.innerHTML = '';
    return;
  }

  dom.userCard.classList.remove('hidden');
  dom.userCard.innerHTML = `
    <div class="user-name">${escapeHtml(state.user.realName || state.user.username || '-')}</div>
    <div class="user-meta">${escapeHtml(state.user.username || '-')} · ${escapeHtml(state.user.department || '-')}</div>
    <div class="user-meta">角色：${escapeHtml((state.user.roles || []).join(', ') || '-')}</div>`;
}

function renderMeta() {
  dom.conversationIdValue.textContent = state.conversationId || '-';
  dom.runIdValue.textContent = state.runId || '-';
  dom.runStatusValue.textContent = state.runStatus || 'IDLE';
  dom.lastEventIdValue.textContent = state.lastEventId || '-';
}

function updateAuthState() {
  const loggedIn = Boolean(state.token && state.user);
  dom.loginForm.classList.toggle('hidden', loggedIn);
  dom.logoutBtn.hidden = !loggedIn;
  dom.sendBtn.disabled = !loggedIn || state.runStatus === 'RUNNING';
  syncControls();
}

function syncControls() {
  const loggedIn = Boolean(state.token && state.user);
  const running = state.runStatus === 'RUNNING';
  dom.sendBtn.disabled = !loggedIn || running;
  dom.cancelBtn.disabled = !loggedIn || !state.runId || !running;
  dom.reconnectBtn.disabled = !loggedIn || !state.runId || running;
  // 续跑入口：仅当有失败且可续跑的 run、且当前不在运行中时展示并启用
  const canResume = loggedIn && Boolean(state.runId) && state.resumable && !running;
  dom.resumeBtn.classList.toggle('hidden', !canResume);
  dom.resumeBtn.disabled = !canResume;
}

function updateRunState(status, hint) {
  state.runStatus = normalizeStatus(status);
  dom.runStatusValue.textContent = state.runStatus;
  dom.statusHint.textContent = hint || statusMessageFor(state.runStatus);
  syncControls();
}

function startElapsedTimer() {
  stopElapsedTimer();
  state.elapsedStartedAt = Date.now();
  updateElapsedBadge();
  state.elapsedTimer = window.setInterval(updateElapsedBadge, 100);
}

function stopElapsedTimer() {
  if (state.elapsedTimer) {
    window.clearInterval(state.elapsedTimer);
    state.elapsedTimer = null;
  }
}

function updateElapsedBadge() {
  if (!state.elapsedStartedAt) {
    dom.elapsedBadge.textContent = '0.0s';
    return;
  }
  const elapsedSeconds = (Date.now() - state.elapsedStartedAt) / 1000;
  dom.elapsedBadge.textContent = `${elapsedSeconds.toFixed(1)}s`;
}

async function fetchJson(url, options = {}, withAuth = true) {
  const headers = new Headers(options.headers || {});
  if (withAuth && state.token) headers.set('Authorization', `Bearer ${state.token}`);
  const response = await fetch(url, { ...options, headers });
  if (!response.ok) throw await buildHttpError(response);
  return response.json();
}

async function buildHttpError(response) {
  const payload = await response.json().catch(() => null);
  return buildErrorFromApi(payload, response.status);
}

function buildErrorFromApi(payload, status) {
  const error = new Error(payload?.message || `请求失败（${status}）`);
  error.status = status;
  error.code = payload?.code;
  return error;
}

function unwrapApiResponse(response) {
  if (!response?.success) {
    throw buildErrorFromApi(response, 500);
  }
  return response.data;
}

function handleApiError(error, fallback) {
  showToast(error?.message || fallback, 'error');
}

function setButtonLoading(button, loading, text) {
  if (!button) return;
  if (loading) {
    button.dataset.originalText = button.textContent || '';
    button.textContent = text;
    button.disabled = true;
  } else {
    button.textContent = button.dataset.originalText || text;
    delete button.dataset.originalText;
    syncControls();
  }
}

function showToast(message, type = 'success') {
  const toast = document.createElement('div');
  toast.className = `toast ${type}`;
  toast.textContent = message;
  document.body.appendChild(toast);
  window.setTimeout(() => toast.remove(), 2600);
}

function readJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key);
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}

function normalizeStatus(status) {
  return String(status || 'IDLE').toUpperCase();
}

function statusMessageFor(status) {
  switch (normalizeStatus(status)) {
    case 'RUNNING': return '正在处理请求...';
    case 'WAITING_USER': return '等待你选择或补充参数。';
    case 'SUCCESS': return '本轮对话已完成。';
    case 'FAILED': return '本轮对话执行失败。';
    case 'CANCELLED': return '本轮对话已取消。';
    default: return '准备就绪。';
  }
}

function formatCost(costTimeMs) {
  if (costTimeMs == null) return '耗时 -';
  return costTimeMs >= 1000 ? `耗时 ${(costTimeMs / 1000).toFixed(2)}s` : `耗时 ${costTimeMs}ms`;
}

function escapeHtml(value) {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function escapeHtmlAttr(value) {
  return escapeHtml(value).replaceAll('`', '&#96;');
}