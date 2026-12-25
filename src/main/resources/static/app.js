/* StudyFlow — Student Task Manager (full-stack frontend)
   The browser only draws the screen and calls the Spring Boot REST API.
   All data lives in MySQL through the backend; the login token (JWT)
   is kept in localStorage so you stay logged in after a refresh.       */
'use strict';

/* ================= Small helpers ================= */

const TOKEN_KEY = 'studyflow.token';
const STUDENT_KEY = 'studyflow.student';
const THEME_KEY = 'studyflow.theme';
const PRIORITY_ORDER = { HIGH: 0, MEDIUM: 1, LOW: 2 };
const $ = (id) => document.getElementById(id);

function pad(n) { return String(n).padStart(2, '0'); }
function toDateStr(date) { return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`; }
function todayStr() { return toDateStr(new Date()); }
function parseDateStr(str) {
  const [y, m, d] = String(str).split('-').map(Number);
  return new Date(y, (m || 1) - 1, d || 1);
}
function addDays(dateStr, days) {
  const d = parseDateStr(dateStr);
  d.setDate(d.getDate() + days);
  return toDateStr(d);
}
function dayDiff(a, b) { return Math.round((parseDateStr(b) - parseDateStr(a)) / 86400000); }
function formatDate(dateStr) {
  return parseDateStr(dateStr).toLocaleDateString(undefined, {
    weekday: 'short', day: 'numeric', month: 'short', year: 'numeric'
  });
}
function relativeDueLabel(due, today) {
  const diff = dayDiff(today, due);
  if (diff === 0) return 'Due today';
  if (diff === 1) return 'Due tomorrow';
  if (diff > 1) return `Due in ${diff} days`;
  if (diff === -1) return 'Overdue by 1 day';
  return `Overdue by ${Math.abs(diff)} days`;
}
function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, (ch) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  }[ch]));
}
function calendarDays(year, month) {
  const first = new Date(year, month, 1);
  const mondayOffset = (first.getDay() + 6) % 7;
  const start = new Date(year, month, 1 - mondayOffset);
  return Array.from({ length: 42 }, (_, i) => {
    const d = new Date(start);
    d.setDate(start.getDate() + i);
    return toDateStr(d);
  });
}
function timeAgo(iso) {
  const seconds = Math.max(1, Math.floor((Date.now() - new Date(iso).getTime()) / 1000));
  if (seconds < 60) return 'just now';
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours} hr ago`;
  const days = Math.floor(hours / 24);
  return days === 1 ? '1 day ago' : `${days} days ago`;
}

/* ================= State + API client ================= */

const state = {
  token: localStorage.getItem(TOKEN_KEY) || null,
  student: JSON.parse(localStorage.getItem(STUDENT_KEY) || 'null'),
  authMode: 'login',
  view: 'dashboard',
  tasks: [],          // all tasks (calendar / progress)
  visibleTasks: [],   // filtered tasks from the API (tasks page)
  subjects: [],
  dashboard: null,
  filters: { search: '', status: 'all', subjectId: 'all', priority: 'all', sort: 'due' },
  calendarCursor: (() => { const d = new Date(); return { year: d.getFullYear(), month: d.getMonth() }; })(),
  selectedDate: todayStr(),
  confirmAction: null
};

let loadingCount = 0;
function setLoading(on) {
  loadingCount = Math.max(0, loadingCount + (on ? 1 : -1));
  $('loadingOverlay').hidden = loadingCount === 0;
}

async function api(path, options = {}) {
  setLoading(true);
  try {
    const response = await fetch(path, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...(state.token ? { Authorization: `Bearer ${state.token}` } : {}),
        ...(options.headers || {})
      }
    });
    if (response.status === 401 && state.token) {
      // Token expired or invalid — back to the login screen.
      clearSession();
      showAuth('Your session expired. Please log in again.');
      throw new Error('Please log in to continue.');
    }
    if (response.status === 204) return null;
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(data.error || `Request failed (${response.status}). Please try again.`);
    }
    return data;
  } finally {
    setLoading(false);
  }
}

async function refreshAll() {
  const [subjects, tasks, dashboard] = await Promise.all([
    api('/api/subjects'),
    api('/api/tasks?sort=due'),
    api('/api/dashboard')
  ]);
  state.subjects = subjects;
  state.tasks = tasks;
  state.dashboard = dashboard;
  await loadVisibleTasks();
  render();
}

async function loadVisibleTasks() {
  const params = new URLSearchParams();
  if (state.filters.search) params.set('search', state.filters.search);
  if (state.filters.status !== 'all') params.set('status', state.filters.status);
  if (state.filters.subjectId !== 'all') params.set('subjectId', state.filters.subjectId);
  if (state.filters.priority !== 'all') params.set('priority', state.filters.priority);
  params.set('sort', state.filters.sort);
  state.visibleTasks = await api(`/api/tasks?${params.toString()}`);
}

/* ================= Rendering ================= */

const VIEW_TITLES = { dashboard: 'Dashboard', tasks: 'All tasks', calendar: 'Calendar', progress: 'Progress', ai: 'AI Assistant' };

function priorityPill(task) {
  const label = task.priority[0] + task.priority.slice(1).toLowerCase();
  return `<span class="pill ${task.priority.toLowerCase()}">${label} priority</span>`;
}
function duePill(task, today) {
  if (task.status === 'COMPLETED') return '<span class="pill low">Completed</span>';
  const cls = task.overdue ? 'overdue' : (task.dueDate === today ? 'today' : '');
  return `<span class="pill ${cls}">${relativeDueLabel(task.dueDate, today)} · ${formatDate(task.dueDate)}</span>`;
}
function subjectPill(task) {
  return `<span class="pill subject" style="background:${escapeHtml(task.subjectColor)}">${escapeHtml(task.subjectName)}</span>`;
}

function render() {
  const today = todayStr();
  renderChrome(today);
  renderDashboard(today);
  renderTasks(today);
  renderCalendar(today);
  renderProgress(today);
  renderSubjectManager();
}

function renderChrome(today) {
  $('pageTitle').textContent = VIEW_TITLES[state.view];
  $('todayLine').textContent = `Today is ${formatDate(today)} — small steps every day.`;
  $('navTaskCount').textContent = state.tasks.filter((t) => t.status !== 'COMPLETED').length;
  if (state.student) {
    $('userName').textContent = state.student.name;
    $('userEmail').textContent = state.student.email;
    $('userAvatar').textContent = state.student.name.trim().charAt(0).toUpperCase() || 'S';
  }
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.view === state.view);
  });
  document.querySelectorAll('.view').forEach((section) => {
    section.classList.toggle('active', section.id === `view-${state.view}`);
  });

  $('subjectList').innerHTML = state.subjects.length
    ? state.subjects.map((subject) => {
        const open = state.tasks.filter(
          (t) => t.subjectId === subject.id && t.status !== 'COMPLETED').length;
        return `
        <button class="subject-row" type="button" data-subject-id="${subject.id}">
          <span class="subject-dot" style="background:${escapeHtml(subject.color)}"></span>
          <span>${escapeHtml(subject.name)}</span>
          <span class="count">${open} open</span>
        </button>`;
      }).join('')
    : '<p class="hint">No subjects yet. Click Manage to add one.</p>';

  const subjectSelect = $('filterSubject');
  subjectSelect.innerHTML = '<option value="all">All subjects</option>' + state.subjects
    .map((s) => `<option value="${s.id}">${escapeHtml(s.name)}</option>`).join('');
  subjectSelect.value = state.filters.subjectId;

  $('taskSubject').innerHTML = state.subjects
    .map((s) => `<option value="${s.id}">${escapeHtml(s.name)}</option>`).join('');

  $('subjectChips').innerHTML = [
    `<button type="button" class="chip ${state.filters.subjectId === 'all' ? 'active' : ''}" data-chip-subject="all">All subjects</button>`,
    ...state.subjects.map((s) => `
      <button type="button" class="chip ${String(state.filters.subjectId) === String(s.id) ? 'active' : ''}"
        data-chip-subject="${s.id}">${escapeHtml(s.name)}</button>`)
  ].join('');
}

function subjectProgressHtml() {
  const rows = state.dashboard ? state.dashboard.subjectProgress : [];
  if (!rows.length) return '<p class="muted">No subjects yet. Click Manage beside Subjects to add one.</p>';
  return rows.map((row) => `
    <div class="subject-progress-row">
      <span class="subject-name">
        <span class="subject-dot" style="background:${escapeHtml(row.color)}"></span>
        <span>${escapeHtml(row.subjectName)}</span>
      </span>
      <div class="progress-track">
        <div class="progress-fill" style="width:${row.percent}%;background:${escapeHtml(row.color)}"></div>
      </div>
      <span class="row-meta">${row.completed}/${row.total} · ${row.percent}%</span>
    </div>`).join('');
}

function miniItem(task, today) {
  return `
    <div class="mini-item" data-edit-task="${task.id}" role="button" tabindex="0" title="Click to edit">
      <span class="subject-dot" style="background:${escapeHtml(task.subjectColor)}"></span>
      <div class="grow">
        <strong>${escapeHtml(task.title)}</strong>
        <small>${escapeHtml(task.subjectName)} · ${relativeDueLabel(task.dueDate, today)}</small>
      </div>
      ${priorityPill(task)}
    </div>`;
}

function renderDashboard(today) {
  const d = state.dashboard;
  if (!d) return;
  const cards = [
    ['📚', d.totalTasks, 'Total tasks'],
    ['✅', d.completedTasks, 'Completed'],
    ['⏳', d.pendingTasks, 'Pending'],
    ['⚠️', d.overdueTasks, 'Overdue']
  ];
  $('statsGrid').innerHTML = cards.map(([icon, value, label]) => `
    <article class="card stat-card">
      <div class="stat-icon" aria-hidden="true">${icon}</div>
      <p class="stat-value">${value}</p>
      <p class="stat-label">${label}</p>
    </article>`).join('');

  $('progressBadge').textContent = `${d.completionPercent}%`;
  $('overallFill').style.width = `${d.completionPercent}%`;
  $('progressMessage').textContent = d.totalTasks === 0
    ? 'Add your first task and your progress will appear here.'
    : `${d.completedTasks} of ${d.totalTasks} tasks completed · ${d.dueToday} due today · ${d.overdueTasks} overdue.`;

  $('priorityBreakdown').innerHTML = d.priorityProgress.map((row) => `
    <div class="breakdown-row">
      <span>${row.priority[0] + row.priority.slice(1).toLowerCase()} priority</span>
      <div class="progress-track"><div class="progress-fill" style="width:${row.percent}%"></div></div>
      <span class="row-meta">${row.completed}/${row.total} done</span>
    </div>`).join('');

  $('upcomingList').innerHTML = d.upcoming.length
    ? d.upcoming.map((task) => miniItem(task, today)).join('')
    : '<p class="muted">Nothing pending. Enjoy the break — or add a new task.</p>';

  $('subjectProgress').innerHTML = subjectProgressHtml();

  const icons = {
    ACCOUNT: '👋', SUBJECT: '📘', TASK_CREATED: '➕',
    TASK_UPDATED: '✏️', TASK_COMPLETED: '✅', TASK_REOPENED: '↩️', TASK_DELETED: '🗑️'
  };
  $('recentActivity').innerHTML = d.recentActivity.length
    ? d.recentActivity.map((item) => `
      <div class="activity-item">
        <span aria-hidden="true">${icons[item.type] || '•'}</span>
        <div>${escapeHtml(item.message)}<small>${timeAgo(item.createdAt)}</small></div>
      </div>`).join('')
    : '<p class="muted">Your recent actions will appear here.</p>';
}

function renderTasks(today) {
  $('resultLine').textContent = `Showing ${state.visibleTasks.length} of ${state.tasks.length} tasks.`;
  $('emptyState').hidden = state.visibleTasks.length !== 0;
  $('sampleTasksBtn').hidden = state.tasks.length !== 0;
  $('taskList').innerHTML = state.visibleTasks.map((task) => `
    <article class="task-card ${task.status === 'COMPLETED' ? 'completed' : ''}">
      <button type="button" class="check ${task.status === 'COMPLETED' ? 'done' : ''}"
        data-toggle-task="${task.id}"
        aria-label="${task.status === 'COMPLETED' ? 'Mark as pending' : 'Mark as completed'}: ${escapeHtml(task.title)}">✓</button>
      <div class="task-body">
        <p class="task-title">${escapeHtml(task.title)}</p>
        ${task.description ? `<p class="task-notes">${escapeHtml(task.description)}</p>` : ''}
        <div class="task-meta">${subjectPill(task)}${priorityPill(task)}${duePill(task, today)}</div>
      </div>
      <div class="task-actions">
        <button type="button" class="small-btn" data-edit-task="${task.id}">Edit</button>
        <button type="button" class="small-btn danger" data-delete-task="${task.id}">Delete</button>
      </div>
    </article>`).join('');
}

function renderCalendar(today) {
  const { year, month } = state.calendarCursor;
  $('calendarTitle').textContent = new Date(year, month, 1)
    .toLocaleDateString(undefined, { month: 'long', year: 'numeric' });

  $('calendarGrid').innerHTML = calendarDays(year, month).map((dateStr) => {
    const dayTasks = state.tasks
      .filter((t) => t.dueDate === dateStr)
      .sort((a, b) => PRIORITY_ORDER[a.priority] - PRIORITY_ORDER[b.priority]);
    const classes = [
      'cal-day',
      parseDateStr(dateStr).getMonth() !== month ? 'other-month' : '',
      dateStr === today ? 'today' : '',
      dateStr === state.selectedDate ? 'selected' : '',
      dayTasks.length ? 'has-tasks' : ''
    ].join(' ');
    return `
      <button type="button" class="${classes}" data-cal-date="${dateStr}"
        aria-label="${formatDate(dateStr)}, ${dayTasks.length} tasks">
        <span class="cal-num">${parseDateStr(dateStr).getDate()}</span>
        ${dayTasks.slice(0, 3).map((t) => `<span class="cal-task ${t.status === 'COMPLETED' ? 'done' : ''}"
          style="background:${escapeHtml(t.subjectColor)}">${escapeHtml(t.title)}</span>`).join('')}
        ${dayTasks.length > 3 ? `<span class="cal-more">+${dayTasks.length - 3} more</span>` : ''}
      </button>`;
  }).join('');

  const selected = state.tasks
    .filter((t) => t.dueDate === state.selectedDate)
    .sort((a, b) => PRIORITY_ORDER[a.priority] - PRIORITY_ORDER[b.priority]);
  $('selectedDateTitle').textContent = `Tasks on ${formatDate(state.selectedDate)}`;
  $('selectedDateTasks').innerHTML = selected.length
    ? selected.map((task) => miniItem(task, today)).join('')
    : '<p class="muted">No tasks on this day. Click “Add for this day” to plan one.</p>';
}

function renderProgress() {
  const d = state.dashboard;
  if (!d) return;
  const circumference = 2 * Math.PI * 52;
  $('ringFill').style.strokeDasharray = String(circumference);
  $('ringFill').style.strokeDashoffset = String(circumference * (1 - d.completionPercent / 100));
  $('ringPercent').textContent = `${d.completionPercent}%`;
  $('ringMessage').textContent = d.totalTasks === 0
    ? 'No tasks yet.'
    : `${d.completedTasks} completed · ${d.pendingTasks} still to do.`;

  const max = Math.max(1, ...d.last7Days.map((day) => day.completed));
  $('weekChart').innerHTML = d.last7Days.map((day) => `
    <div class="week-col">
      <span class="week-count">${day.completed || ''}</span>
      <div class="week-bar" style="height:${Math.max(6, (day.completed / max) * 96)}px"></div>
      <small>${parseDateStr(day.date).toLocaleDateString(undefined, { weekday: 'short' })}</small>
    </div>`).join('');

  const best = [...d.subjectProgress].sort((a, b) => b.percent - a.percent)[0];
  const insights = [];
  if (d.overdueTasks > 0) insights.push(`⚠️ You have <strong>${d.overdueTasks} overdue</strong> task${d.overdueTasks > 1 ? 's' : ''}. Start with the oldest one — finishing it will feel great.`);
  if (d.dueToday > 0) insights.push(`📌 <strong>${d.dueToday}</strong> task${d.dueToday > 1 ? 's are' : ' is'} due today.`);
  if (best && best.total > 0) insights.push(`🏆 Your strongest subject is <strong>${escapeHtml(best.subjectName)}</strong> at ${best.percent}% complete.`);
  if (!insights.length) insights.push('🌱 Add tasks and complete them to unlock insights here.');
  $('insights').innerHTML = insights.map((text) => `<div class="insight">${text}</div>`).join('');
  $('subjectReport').innerHTML = subjectProgressHtml();
}

function renderSubjectManager() {
  $('subjectManagerList').innerHTML = state.subjects.length
    ? state.subjects.map((subject) => `
      <div class="subject-manager-row">
        <span class="subject-dot" style="background:${escapeHtml(subject.color)}"></span>
        <div class="grow">
          <strong>${escapeHtml(subject.name)}</strong>
          <small>${subject.taskCount} tasks · ${subject.completedCount} completed</small>
        </div>
        <button type="button" class="small-btn" data-edit-subject="${subject.id}">Edit</button>
        <button type="button" class="small-btn danger" data-delete-subject="${subject.id}">Delete</button>
      </div>`).join('')
    : '<p class="muted">No subjects yet. Add your first subject above.</p>';
}

/* ================= Actions ================= */

let toastTimer = null;
function toast(message) {
  const el = $('toast');
  el.textContent = message;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 3000);
}

function switchView(view) {
  state.view = view;
  render();
  window.scrollTo({ top: 0, behavior: 'smooth' });
}

/* ================= AI Assistant ================= */

// AI text is plain/markdown-ish. Escape HTML first (never trust AI output),
// then add simple formatting: **bold**, bullet lines and paragraphs.
function aiTextHtml(text) {
  return escapeHtml(text)
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .split(/\n{2,}/)
    .map((block) => {
      const lines = block.split('\n').filter((line) => line.trim() !== '');
      if (lines.length && lines.every((line) => /^\s*[-•]/.test(line))) {
        return '<ul>' + lines
          .map((line) => `<li>${line.replace(/^\s*[-•]\s*/, '')}</li>`).join('') + '</ul>';
      }
      return '<p>' + lines.join('<br>') + '</p>';
    })
    .join('');
}

async function withAiLoading(button, loadingText, work) {
  const original = button.textContent;
  button.disabled = true;
  button.textContent = loadingText;
  try {
    await work();
  } catch (error) {
    toast(error.message);
  } finally {
    button.disabled = false;
    button.textContent = original;
  }
}

function showAiBadge(id, aiPowered) {
  const badge = $(id);
  badge.hidden = false;
  badge.textContent = aiPowered ? '✨ AI powered' : 'Smart rules';
}

async function askAi() {
  const question = $('aiQuestion').value.trim();
  if (!question) {
    toast('Please type your doubt first.');
    $('aiQuestion').focus();
    return;
  }
  await withAiLoading($('aiAskBtn'), 'Thinking…', async () => {
    const data = await api('/api/ai/ask', {
      method: 'POST',
      body: JSON.stringify({ question })
    });
    const box = $('aiAnswer');
    box.innerHTML = aiTextHtml(data.answer);
    box.hidden = false;
    showAiBadge('aiAskBadge', data.aiPowered);
  });
}

async function makeStudyPlan() {
  const examDate = $('aiExamDate').value || null;
  const hours = parseInt($('aiHours').value, 10);
  await withAiLoading($('aiPlanBtn'), 'Making your plan…', async () => {
    const data = await api('/api/ai/study-plan', {
      method: 'POST',
      body: JSON.stringify({
        examDate,
        hoursPerDay: Number.isFinite(hours) ? Math.min(12, Math.max(1, hours)) : null
      })
    });
    const box = $('aiPlan');
    box.innerHTML = aiTextHtml(data.plan);
    box.hidden = false;
    showAiBadge('aiPlanBadge', data.aiPowered);
    toast('Your study plan is ready 📅');
  });
}

async function loadSuggestions() {
  await withAiLoading($('aiTipsBtn'), 'Thinking…', async () => {
    const data = await api('/api/ai/suggestions');
    const box = $('aiTips');
    box.innerHTML = data.suggestions
      .map((tip) => `<div class="insight">${aiTextHtml(tip)}</div>`).join('');
    box.hidden = false;
    showAiBadge('aiTipsBadge', data.aiPowered);
  });
}

function showAuth(errorMessage = '') {
  $('authScreen').hidden = false;
  $('appShell').hidden = true;
  $('authError').textContent = errorMessage;
}
function showApp() {
  $('authScreen').hidden = true;
  $('appShell').hidden = false;
}
function clearSession() {
  state.token = null;
  state.student = null;
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(STUDENT_KEY);
}
function saveSession(data) {
  state.token = data.token;
  state.student = data.student;
  localStorage.setItem(TOKEN_KEY, data.token);
  localStorage.setItem(STUDENT_KEY, JSON.stringify(data.student));
}

function setAuthMode(mode) {
  state.authMode = mode;
  const registering = mode === 'register';
  $('tabLogin').classList.toggle('active', !registering);
  $('tabRegister').classList.toggle('active', registering);
  $('authNameRow').hidden = !registering;
  $('authName').required = registering;
  $('authTitle').textContent = registering ? 'Create your account' : 'Welcome back';
  $('authSubtitle').textContent = registering
    ? 'One free account for all your subjects, tasks and progress.'
    : 'Log in to see your tasks, subjects and progress.';
  $('authSubmit').textContent = registering ? 'Create account' : 'Log in';
  $('authPassword').autocomplete = registering ? 'new-password' : 'current-password';
  $('authError').textContent = '';
}

async function handleAuthSubmit(event) {
  event.preventDefault();
  $('authError').textContent = '';
  const email = $('authEmail').value.trim();
  const password = $('authPassword').value;
  try {
    const data = state.authMode === 'register'
      ? await api('/api/auth/register', {
          method: 'POST',
          body: JSON.stringify({ name: $('authName').value.trim(), email, password })
        })
      : await api('/api/auth/login', {
          method: 'POST',
          body: JSON.stringify({ email, password })
        });
    saveSession(data);
    showApp();
    await refreshAll();
    toast(state.authMode === 'register'
      ? `Welcome to StudyFlow, ${data.student.name}! 🎉`
      : `Welcome back, ${data.student.name}!`);
  } catch (error) {
    $('authError').textContent = error.message;
  }
}

async function logout() {
  try { await api('/api/auth/logout', { method: 'POST' }); } catch { /* token is discarded anyway */ }
  clearSession();
  state.tasks = []; state.visibleTasks = []; state.subjects = []; state.dashboard = null;
  showAuth();
  toast('Logged out. See you soon!');
}

function openTaskModal(task = null, presetDate = null) {
  if (!state.subjects.length) {
    toast('Add a subject first — click Manage beside Subjects.');
    openSubjectsModal();
    return;
  }
  $('modalTitle').textContent = task ? 'Edit task' : 'Add task';
  $('saveTaskBtn').textContent = task ? 'Save changes' : 'Save task';
  $('taskId').value = task ? task.id : '';
  $('taskTitle').value = task ? task.title : '';
  $('taskSubject').value = task ? task.subjectId : state.subjects[0].id;
  $('taskDue').value = task ? task.dueDate : (presetDate || todayStr());
  $('taskPriority').value = task ? task.priority : 'MEDIUM';
  $('taskStatus').value = task ? task.status : 'PENDING';
  $('taskNotes').value = task ? (task.description || '') : '';
  $('formError').textContent = '';
  $('modalBackdrop').hidden = false;
  setTimeout(() => $('taskTitle').focus(), 30);
}
function closeTaskModal() { $('modalBackdrop').hidden = true; }

async function handleTaskSubmit(event) {
  event.preventDefault();
  const id = $('taskId').value;
  const payload = {
    title: $('taskTitle').value.trim(),
    description: $('taskNotes').value.trim(),
    dueDate: $('taskDue').value,
    priority: $('taskPriority').value,
    status: $('taskStatus').value,
    subjectId: Number($('taskSubject').value)
  };
  if (!payload.title) { $('formError').textContent = 'Please enter a task title.'; return; }
  if (!payload.dueDate) { $('formError').textContent = 'Please choose a due date.'; return; }
  try {
    if (id) {
      await api(`/api/tasks/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Task updated ✓');
    } else {
      await api('/api/tasks', { method: 'POST', body: JSON.stringify(payload) });
      toast('Task added ✓');
    }
    closeTaskModal();
    await refreshAll();
  } catch (error) {
    $('formError').textContent = error.message;
  }
}

async function toggleTask(id) {
  try {
    const updated = await api(`/api/tasks/${id}/toggle`, { method: 'PATCH' });
    toast(updated.status === 'COMPLETED' ? 'Nice work — task completed 🎉' : 'Marked as pending');
    await refreshAll();
  } catch (error) {
    toast(error.message);
  }
}

function askConfirm(title, text, buttonLabel, action) {
  $('confirmTitle').textContent = title;
  $('confirmText').textContent = text;
  $('confirmDelete').textContent = buttonLabel;
  state.confirmAction = action;
  $('confirmBackdrop').hidden = false;
}

function openSubjectsModal() {
  resetSubjectForm();
  renderSubjectManager();
  $('subjectsBackdrop').hidden = false;
}
function resetSubjectForm() {
  $('subjectId').value = '';
  $('subjectName').value = '';
  $('subjectColor').value = '#5b5bd6';
  $('saveSubjectBtn').textContent = 'Add subject';
  $('cancelSubjectEdit').hidden = true;
  $('subjectError').textContent = '';
}

async function handleSubjectSubmit(event) {
  event.preventDefault();
  const id = $('subjectId').value;
  const payload = { name: $('subjectName').value.trim(), color: $('subjectColor').value };
  if (!payload.name) { $('subjectError').textContent = 'Please enter a subject name.'; return; }
  try {
    if (id) {
      await api(`/api/subjects/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Subject updated ✓');
    } else {
      await api('/api/subjects', { method: 'POST', body: JSON.stringify(payload) });
      toast('Subject added ✓');
    }
    resetSubjectForm();
    await refreshAll();
  } catch (error) {
    $('subjectError').textContent = error.message;
  }
}

async function addSampleTasks() {
  if (!state.subjects.length) { toast('Add a subject first.'); return; }
  const today = todayStr();
  const byName = (name) => state.subjects.find((s) => s.name === name) || state.subjects[0];
  const samples = [
    ['Finish DBMS assignment', 'Computer Science', 0, 'HIGH', 'ER diagram + normalisation questions'],
    ['Revise integration formulas', 'Mathematics', 1, 'MEDIUM', 'Chapter 7, practice set B'],
    ['Physics lab report', 'Physics', 3, 'HIGH', 'Pendulum experiment, include graphs'],
    ['Read English essay draft', 'English', 2, 'LOW', 'Check introduction and conclusion'],
    ['Chemistry notes — organic basics', 'Chemistry', 5, 'MEDIUM', ''],
    ['Prepare seminar slides', 'English', 7, 'LOW', '10 slides maximum']
  ];
  try {
    for (const [title, subjectName, offset, priority, description] of samples) {
      await api('/api/tasks', {
        method: 'POST',
        body: JSON.stringify({
          title, description, priority, status: 'PENDING',
          dueDate: addDays(today, offset), subjectId: byName(subjectName).id
        })
      });
    }
    await refreshAll();
    switchView('dashboard');
    toast('Sample tasks added — make them yours! 🌱');
  } catch (error) {
    toast(error.message);
  }
}

function exportTasks() {
  const backup = {
    app: 'StudyFlow',
    exportedAt: new Date().toISOString(),
    subjects: state.subjects.map((s) => ({ name: s.name, color: s.color })),
    tasks: state.tasks.map((t) => ({
      title: t.title, description: t.description, dueDate: t.dueDate,
      priority: t.priority, status: t.status, subjectName: t.subjectName
    }))
  };
  const blob = new Blob([JSON.stringify(backup, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `studyflow-backup-${todayStr()}.json`;
  link.click();
  URL.revokeObjectURL(url);
  toast('Backup downloaded ✓');
}

async function importTasks(file) {
  try {
    const parsed = JSON.parse(await file.text());
    // Accept both the new backup format and the old localStorage format (a plain list).
    const importedSubjects = Array.isArray(parsed.subjects) ? parsed.subjects : [];
    const importedTasks = Array.isArray(parsed.tasks) ? parsed.tasks
      : (Array.isArray(parsed) ? parsed : null);
    if (!importedTasks) throw new Error('That file is not a valid StudyFlow backup.');

    const subjectByName = new Map(state.subjects.map((s) => [s.name.toLowerCase(), s]));
    for (const subject of importedSubjects) {
      if (subject && subject.name && !subjectByName.has(subject.name.toLowerCase())) {
        const created = await api('/api/subjects', {
          method: 'POST',
          body: JSON.stringify({
            name: subject.name,
            color: /^#[0-9a-fA-F]{6}$/.test(subject.color || '') ? subject.color : '#5b5bd6'
          })
        });
        subjectByName.set(created.name.toLowerCase(), created);
      }
    }

    let count = 0;
    for (const task of importedTasks) {
      const subjectName = task.subjectName || task.subject || 'General';
      let subject = subjectByName.get(String(subjectName).toLowerCase());
      if (!subject) {
        subject = await api('/api/subjects', {
          method: 'POST',
          body: JSON.stringify({ name: String(subjectName).slice(0, 60), color: '#5b5bd6' })
        });
        subjectByName.set(subject.name.toLowerCase(), subject);
      }
      await api('/api/tasks', {
        method: 'POST',
        body: JSON.stringify({
          title: String(task.title || 'Imported task').slice(0, 150),
          description: task.description || task.notes || '',
          dueDate: task.dueDate || todayStr(),
          priority: ['LOW', 'MEDIUM', 'HIGH'].includes(String(task.priority).toUpperCase())
            ? String(task.priority).toUpperCase() : 'MEDIUM',
          status: String(task.status).toUpperCase() === 'COMPLETED' ? 'COMPLETED' : 'PENDING',
          subjectId: subject.id
        })
      });
      count += 1;
    }
    await refreshAll();
    toast(`Imported ${count} tasks ✓`);
  } catch (error) {
    toast(error.message || 'Import failed. Please check the file.');
  }
}

function applyTheme(theme) {
  document.body.classList.toggle('dark', theme === 'dark');
  $('themeBtn').textContent = theme === 'dark' ? '☀️ Light mode' : '🌙 Dark mode';
  try { localStorage.setItem(THEME_KEY, theme); } catch { /* ignore */ }
}

/* ================= Events ================= */

let searchTimer = null;
function scheduleFilterRefresh() {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(async () => {
    try {
      await loadVisibleTasks();
      render();
    } catch (error) {
      toast(error.message);
    }
  }, 250);
}

function bindEvents() {
  $('tabLogin').addEventListener('click', () => setAuthMode('login'));
  $('tabRegister').addEventListener('click', () => setAuthMode('register'));
  $('authForm').addEventListener('submit', handleAuthSubmit);
  $('logoutBtn').addEventListener('click', logout);

  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.view));
  });
  document.querySelectorAll('[data-goto]').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.goto));
  });
  ['addTaskBtn', 'addTaskBtnSide', 'emptyAddBtn'].forEach((id) => {
    $(id).addEventListener('click', () => openTaskModal());
  });
  $('sampleTasksBtn').addEventListener('click', addSampleTasks);
  $('addForDateBtn').addEventListener('click', () => openTaskModal(null, state.selectedDate));
  $('closeModal').addEventListener('click', closeTaskModal);
  $('cancelModal').addEventListener('click', closeTaskModal);
  $('taskForm').addEventListener('submit', handleTaskSubmit);

  $('manageSubjectsBtn').addEventListener('click', openSubjectsModal);
  $('closeSubjects').addEventListener('click', () => { $('subjectsBackdrop').hidden = true; });
  $('subjectForm').addEventListener('submit', handleSubjectSubmit);
  $('cancelSubjectEdit').addEventListener('click', resetSubjectForm);

  $('confirmCancel').addEventListener('click', () => { $('confirmBackdrop').hidden = true; });
  $('confirmDelete').addEventListener('click', async () => {
    $('confirmBackdrop').hidden = true;
    if (state.confirmAction) {
      const action = state.confirmAction;
      state.confirmAction = null;
      await action();
    }
  });

  $('aiAskBtn').addEventListener('click', askAi);
  $('aiQuestion').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) askAi();
  });
  $('aiPlanBtn').addEventListener('click', makeStudyPlan);
  $('aiTipsBtn').addEventListener('click', loadSuggestions);
  $('aiExamDate').min = addDays(todayStr(), 1);

  $('exportBtn').addEventListener('click', exportTasks);
  $('importFile').addEventListener('change', (e) => {
    if (e.target.files[0]) importTasks(e.target.files[0]);
    e.target.value = '';
  });
  $('themeBtn').addEventListener('click', () => {
    applyTheme(document.body.classList.contains('dark') ? 'light' : 'dark');
  });

  $('filterSearch').addEventListener('input', (e) => {
    state.filters.search = e.target.value;
    scheduleFilterRefresh();
  });
  $('globalSearch').addEventListener('input', (e) => {
    state.filters.search = e.target.value;
    $('filterSearch').value = e.target.value;
    if (state.view !== 'tasks') state.view = 'tasks';
    scheduleFilterRefresh();
  });
  $('filterStatus').addEventListener('change', (e) => {
    state.filters.status = e.target.value;
    scheduleFilterRefresh();
  });
  $('filterSubject').addEventListener('change', (e) => {
    state.filters.subjectId = e.target.value;
    scheduleFilterRefresh();
  });
  $('filterPriority').addEventListener('change', (e) => {
    state.filters.priority = e.target.value;
    scheduleFilterRefresh();
  });
  $('sortBy').addEventListener('change', (e) => {
    state.filters.sort = e.target.value;
    scheduleFilterRefresh();
  });
  $('clearFilters').addEventListener('click', () => {
    state.filters = { search: '', status: 'all', subjectId: 'all', priority: 'all', sort: 'due' };
    $('filterSearch').value = ''; $('globalSearch').value = '';
    $('filterStatus').value = 'all'; $('filterPriority').value = 'all'; $('sortBy').value = 'due';
    scheduleFilterRefresh();
  });

  const moveMonth = (delta) => {
    const d = new Date(state.calendarCursor.year, state.calendarCursor.month + delta, 1);
    state.calendarCursor = { year: d.getFullYear(), month: d.getMonth() };
    renderCalendar(todayStr());
  };
  $('calPrev').addEventListener('click', () => moveMonth(-1));
  $('calNext').addEventListener('click', () => moveMonth(1));
  $('calToday').addEventListener('click', () => {
    const d = new Date();
    state.calendarCursor = { year: d.getFullYear(), month: d.getMonth() };
    state.selectedDate = todayStr();
    renderCalendar(todayStr());
  });

  document.addEventListener('click', async (event) => {
    const toggle = event.target.closest('[data-toggle-task]');
    if (toggle) { await toggleTask(Number(toggle.dataset.toggleTask)); return; }

    const edit = event.target.closest('[data-edit-task]');
    if (edit) {
      const task = state.tasks.find((t) => t.id === Number(edit.dataset.editTask));
      if (task) openTaskModal(task);
      return;
    }

    const del = event.target.closest('[data-delete-task]');
    if (del) {
      const task = state.tasks.find((t) => t.id === Number(del.dataset.deleteTask));
      if (task) {
        askConfirm('Delete this task?',
          `“${task.title}” (${task.subjectName}) will be removed permanently.`,
          'Yes, delete',
          async () => {
            try {
              await api(`/api/tasks/${task.id}`, { method: 'DELETE' });
              toast('Task deleted');
              await refreshAll();
            } catch (error) { toast(error.message); }
          });
      }
      return;
    }

    const chip = event.target.closest('[data-chip-subject]');
    if (chip) {
      state.filters.subjectId = chip.dataset.chipSubject;
      scheduleFilterRefresh();
      return;
    }

    const subjectRow = event.target.closest('[data-subject-id]');
    if (subjectRow) {
      state.filters.subjectId = subjectRow.dataset.subjectId;
      state.view = 'tasks';
      scheduleFilterRefresh();
      return;
    }

    const editSubject = event.target.closest('[data-edit-subject]');
    if (editSubject) {
      const subject = state.subjects.find((s) => s.id === Number(editSubject.dataset.editSubject));
      if (subject) {
        $('subjectId').value = subject.id;
        $('subjectName').value = subject.name;
        $('subjectColor').value = subject.color;
        $('saveSubjectBtn').textContent = 'Save subject';
        $('cancelSubjectEdit').hidden = false;
        $('subjectName').focus();
      }
      return;
    }

    const deleteSubject = event.target.closest('[data-delete-subject]');
    if (deleteSubject) {
      const subject = state.subjects.find((s) => s.id === Number(deleteSubject.dataset.deleteSubject));
      if (subject) {
        askConfirm('Delete this subject?',
          `“${subject.name}” and its ${subject.taskCount} task(s) will be removed permanently.`,
          'Yes, delete',
          async () => {
            try {
              await api(`/api/subjects/${subject.id}`, { method: 'DELETE' });
              if (String(state.filters.subjectId) === String(subject.id)) {
                state.filters.subjectId = 'all';
              }
              toast('Subject deleted');
              await refreshAll();
            } catch (error) { toast(error.message); }
          });
      }
      return;
    }

    const calDay = event.target.closest('[data-cal-date]');
    if (calDay) {
      state.selectedDate = calDay.dataset.calDate;
      const d = parseDateStr(state.selectedDate);
      state.calendarCursor = { year: d.getFullYear(), month: d.getMonth() };
      renderCalendar(todayStr());
    }
  });

  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
      closeTaskModal();
      $('confirmBackdrop').hidden = true;
      $('subjectsBackdrop').hidden = true;
    }
    if (event.key === 'Enter' && event.target.matches?.('[data-edit-task]')) {
      const task = state.tasks.find((t) => t.id === Number(event.target.dataset.editTask));
      if (task) openTaskModal(task);
    }
  });

  [$('modalBackdrop'), $('confirmBackdrop'), $('subjectsBackdrop')].forEach((backdrop) => {
    backdrop.addEventListener('click', (event) => {
      if (event.target === backdrop) backdrop.hidden = true;
    });
  });
}

/* ================= Start ================= */

async function start() {
  bindEvents();
  applyTheme(localStorage.getItem(THEME_KEY) || 'light');
  setAuthMode('login');
  if (!state.token) {
    showAuth();
    return;
  }
  try {
    state.student = await api('/api/auth/me');
    localStorage.setItem(STUDENT_KEY, JSON.stringify(state.student));
    showApp();
    await refreshAll();
  } catch {
    clearSession();
    showAuth();
  }
}

start();
