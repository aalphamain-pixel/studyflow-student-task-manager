/* StudyFlow — Student Task Manager
   Plain JavaScript, no libraries. Read it top to bottom:
   1) small helper functions   2) data + saving   3) drawing the screen
   4) button / form events     5) start the app                        */
'use strict';

/* ================= 1) Helpers (pure functions — easy to test) ================= */

const STORAGE_KEY = 'studyflow.tasks.v1';
const THEME_KEY = 'studyflow.theme';
const PRIORITY_ORDER = { high: 0, medium: 1, low: 2 };
const SUBJECT_COLORS = ['#5b5bd6', '#0891b2', '#16a34a', '#d97706', '#db2777', '#7c3aed', '#2563eb', '#0d9488'];

function pad(n) { return String(n).padStart(2, '0'); }

/** Local date -> "YYYY-MM-DD" (we avoid toISOString because of time zones). */
function toDateStr(date) {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}
function todayStr(now = new Date()) { return toDateStr(now); }

function parseDateStr(str) {
  const [y, m, d] = String(str).split('-').map(Number);
  return new Date(y, (m || 1) - 1, d || 1);
}
function addDays(dateStr, days) {
  const d = parseDateStr(dateStr);
  d.setDate(d.getDate() + days);
  return toDateStr(d);
}
/** Whole days from a to b (b - a). */
function dayDiff(a, b) {
  return Math.round((parseDateStr(b) - parseDateStr(a)) / 86400000);
}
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
function subjectColor(subject) {
  let hash = 0;
  for (const ch of String(subject)) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
  return SUBJECT_COLORS[hash % SUBJECT_COLORS.length];
}
function isOverdue(task, today) {
  return task.status !== 'completed' && task.dueDate < today;
}

function computeStats(tasks, today) {
  const total = tasks.length;
  const completed = tasks.filter((t) => t.status === 'completed').length;
  const pending = total - completed;
  const overdue = tasks.filter((t) => isOverdue(t, today)).length;
  const dueToday = tasks.filter((t) => t.status !== 'completed' && t.dueDate === today).length;
  const percent = total === 0 ? 0 : Math.round((completed / total) * 100);
  return { total, completed, pending, overdue, dueToday, percent };
}

function subjectStats(tasks) {
  const map = new Map();
  for (const task of tasks) {
    if (!map.has(task.subject)) map.set(task.subject, { subject: task.subject, total: 0, completed: 0, pending: 0 });
    const row = map.get(task.subject);
    row.total += 1;
    if (task.status === 'completed') row.completed += 1; else row.pending += 1;
  }
  return [...map.values()]
    .map((row) => ({ ...row, percent: row.total ? Math.round((row.completed / row.total) * 100) : 0 }))
    .sort((a, b) => a.subject.localeCompare(b.subject));
}

function filterTasks(tasks, options = {}) {
  const {
    search = '', status = 'all', subject = 'all',
    priority = 'all', sort = 'due', today = todayStr()
  } = options;
  const query = search.trim().toLowerCase();

  const result = tasks.filter((task) => {
    if (subject !== 'all' && task.subject !== subject) return false;
    if (priority !== 'all' && task.priority !== priority) return false;
    if (status === 'pending' && task.status === 'completed') return false;
    if (status === 'completed' && task.status !== 'completed') return false;
    if (status === 'overdue' && !isOverdue(task, today)) return false;
    if (status === 'today' && !(task.status !== 'completed' && task.dueDate === today)) return false;
    if (query) {
      const haystack = `${task.title} ${task.subject} ${task.notes || ''}`.toLowerCase();
      if (!haystack.includes(query)) return false;
    }
    return true;
  });

  const byDue = (a, b) => a.dueDate.localeCompare(b.dueDate)
    || PRIORITY_ORDER[a.priority] - PRIORITY_ORDER[b.priority];
  if (sort === 'due') result.sort(byDue);
  else if (sort === 'priority') result.sort((a, b) => PRIORITY_ORDER[a.priority] - PRIORITY_ORDER[b.priority] || byDue(a, b));
  else if (sort === 'created') result.sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));
  else if (sort === 'title') result.sort((a, b) => a.title.localeCompare(b.title));
  return result;
}

/** 42 date strings (6 weeks, Monday first) covering the given month. */
function calendarDays(year, month) {
  const first = new Date(year, month, 1);
  const mondayOffset = (first.getDay() + 6) % 7; // Mon=0 … Sun=6
  const start = new Date(year, month, 1 - mondayOffset);
  return Array.from({ length: 42 }, (_, i) => {
    const d = new Date(start);
    d.setDate(start.getDate() + i);
    return toDateStr(d);
  });
}

/** Returns an error message, or '' when the input is valid. */
function validateTaskInput(input) {
  if (!input.title || !input.title.trim()) return 'Please enter a task title.';
  if (!input.subject || !input.subject.trim()) return 'Please enter a subject.';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(input.dueDate || '')) return 'Please choose a due date.';
  if (!['low', 'medium', 'high'].includes(input.priority)) return 'Please choose a priority.';
  return '';
}

function makeId() {
  return `task-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

/* ================= 2) Data + saving (localStorage) ================= */

function seedTasks(today) {
  const seed = [
    ['Finish DBMS assignment', 'Computer Science', 0, 'high', 'pending', 'ER diagram + normalisation questions'],
    ['Revise integration formulas', 'Mathematics', 1, 'medium', 'pending', 'Chapter 7, practice set B'],
    ['Physics lab report', 'Physics', 3, 'high', 'pending', 'Pendulum experiment, include graphs'],
    ['Read English essay draft', 'English', -1, 'low', 'pending', 'Check introduction and conclusion'],
    ['Chemistry notes — organic basics', 'Chemistry', 5, 'medium', 'pending', ''],
    ['Submit programming lab file', 'Computer Science', -2, 'high', 'completed', ''],
    ['Maths homework — trigonometry', 'Mathematics', -1, 'medium', 'completed', ''],
    ['Prepare seminar slides', 'English', 7, 'low', 'pending', '10 slides maximum']
  ];
  return seed.map(([title, subject, offset, priority, status, notes], i) => ({
    id: `seed-${i + 1}`,
    title, subject, priority, status, notes,
    dueDate: addDays(today, offset),
    createdAt: addDays(today, -6 + i),
    completedAt: status === 'completed' ? addDays(today, offset + 1) : null
  }));
}

function loadTasks() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw === null) {
      const seeded = seedTasks(todayStr());
      localStorage.setItem(STORAGE_KEY, JSON.stringify(seeded));
      return seeded;
    }
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return seedTasks(todayStr());
  }
}
function saveTasks() {
  try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state.tasks)); } catch { /* storage full/blocked */ }
}

/* ================= 3) App state + drawing the screen ================= */

const state = {
  tasks: [],
  view: 'dashboard',
  filters: { search: '', status: 'all', subject: 'all', priority: 'all', sort: 'due' },
  calendarCursor: (() => { const d = new Date(); return { year: d.getFullYear(), month: d.getMonth() }; })(),
  selectedDate: todayStr(),
  pendingDeleteId: null
};

const $ = (id) => document.getElementById(id);
const VIEW_TITLES = { dashboard: 'Dashboard', tasks: 'All tasks', calendar: 'Calendar', progress: 'Progress' };

function priorityPill(task) {
  const label = task.priority[0].toUpperCase() + task.priority.slice(1);
  return `<span class="pill ${task.priority}">${label} priority</span>`;
}
function duePill(task, today) {
  if (task.status === 'completed') return `<span class="pill low">Completed</span>`;
  const cls = isOverdue(task, today) ? 'overdue' : (task.dueDate === today ? 'today' : '');
  return `<span class="pill ${cls}">${relativeDueLabel(task.dueDate, today)} · ${formatDate(task.dueDate)}</span>`;
}
function subjectPill(task) {
  return `<span class="pill subject" style="background:${subjectColor(task.subject)}">${escapeHtml(task.subject)}</span>`;
}

function render() {
  const today = todayStr();
  renderChrome(today);
  renderDashboard(today);
  renderTasks(today);
  renderCalendar(today);
  renderProgress(today);
}

function renderChrome(today) {
  $('pageTitle').textContent = VIEW_TITLES[state.view];
  $('todayLine').textContent = `Today is ${formatDate(today)} — small steps every day.`;
  $('navTaskCount').textContent = state.tasks.filter((t) => t.status !== 'completed').length;
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.view === state.view);
  });
  document.querySelectorAll('.view').forEach((section) => {
    section.classList.toggle('active', section.id === `view-${state.view}`);
  });

  const subjects = subjectStats(state.tasks);
  $('subjectList').innerHTML = subjects.length
    ? subjects.map((row) => `
        <button class="subject-row" type="button" data-subject="${escapeHtml(row.subject)}">
          <span class="subject-dot" style="background:${subjectColor(row.subject)}"></span>
          <span>${escapeHtml(row.subject)}</span>
          <span class="count">${row.pending} open</span>
        </button>`).join('')
    : '<p class="hint">No subjects yet. Add a task to create one.</p>';

  const subjectSelect = $('filterSubject');
  const current = state.filters.subject;
  subjectSelect.innerHTML = '<option value="all">All subjects</option>' + subjects
    .map((row) => `<option value="${escapeHtml(row.subject)}">${escapeHtml(row.subject)}</option>`).join('');
  subjectSelect.value = subjects.some((r) => r.subject === current) ? current : 'all';
  if (subjectSelect.value !== current) state.filters.subject = subjectSelect.value;

  $('subjectSuggestions').innerHTML = subjects
    .map((row) => `<option value="${escapeHtml(row.subject)}"></option>`).join('');

  $('subjectChips').innerHTML = ['all', ...subjects.map((r) => r.subject)].map((subject) => `
    <button type="button" class="chip ${state.filters.subject === subject ? 'active' : ''}"
      data-chip-subject="${escapeHtml(subject)}">${subject === 'all' ? 'All subjects' : escapeHtml(subject)}</button>
  `).join('');
}

function renderDashboard(today) {
  const stats = computeStats(state.tasks, today);
  const cards = [
    ['📚', stats.total, 'Total tasks'],
    ['✅', stats.completed, 'Completed'],
    ['⏳', stats.pending, 'Pending'],
    ['⚠️', stats.overdue, 'Overdue']
  ];
  $('statsGrid').innerHTML = cards.map(([icon, value, label]) => `
    <article class="card stat-card">
      <div class="stat-icon" aria-hidden="true">${icon}</div>
      <p class="stat-value">${value}</p>
      <p class="stat-label">${label}</p>
    </article>`).join('');

  $('progressBadge').textContent = `${stats.percent}%`;
  $('overallFill').style.width = `${stats.percent}%`;
  $('progressMessage').textContent = stats.total === 0
    ? 'Add your first task and your progress will appear here.'
    : `${stats.completed} of ${stats.total} tasks completed · ${stats.dueToday} due today · ${stats.overdue} overdue.`;

  $('priorityBreakdown').innerHTML = ['high', 'medium', 'low'].map((priority) => {
    const inPriority = state.tasks.filter((t) => t.priority === priority);
    const done = inPriority.filter((t) => t.status === 'completed').length;
    const pct = inPriority.length ? Math.round((done / inPriority.length) * 100) : 0;
    return `
      <div class="breakdown-row">
        <span>${priority[0].toUpperCase() + priority.slice(1)} priority</span>
        <div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>
        <span class="row-meta">${done}/${inPriority.length} done</span>
      </div>`;
  }).join('');

  const upcoming = filterTasks(state.tasks, { status: 'pending', sort: 'due', today }).slice(0, 5);
  $('upcomingList').innerHTML = upcoming.length
    ? upcoming.map((task) => miniItem(task, today)).join('')
    : '<p class="muted">Nothing pending. Enjoy the break — or add a new task.</p>';

  $('subjectProgress').innerHTML = subjectProgressHtml();
}

function miniItem(task, today) {
  return `
    <div class="mini-item" data-edit-task="${task.id}" role="button" tabindex="0" title="Click to edit">
      <span class="subject-dot" style="background:${subjectColor(task.subject)}"></span>
      <div class="grow">
        <strong>${escapeHtml(task.title)}</strong>
        <small>${escapeHtml(task.subject)} · ${relativeDueLabel(task.dueDate, today)}</small>
      </div>
      ${priorityPill(task)}
    </div>`;
}

function subjectProgressHtml() {
  const rows = subjectStats(state.tasks);
  if (!rows.length) return '<p class="muted">No subjects yet.</p>';
  return rows.map((row) => `
    <div class="subject-progress-row">
      <span class="subject-name">
        <span class="subject-dot" style="background:${subjectColor(row.subject)}"></span>
        <span>${escapeHtml(row.subject)}</span>
      </span>
      <div class="progress-track">
        <div class="progress-fill" style="width:${row.percent}%;background:${subjectColor(row.subject)}"></div>
      </div>
      <span class="row-meta">${row.completed}/${row.total} · ${row.percent}%</span>
    </div>`).join('');
}

function renderTasks(today) {
  const visible = filterTasks(state.tasks, { ...state.filters, today });
  $('resultLine').textContent = `Showing ${visible.length} of ${state.tasks.length} tasks.`;
  $('emptyState').hidden = visible.length !== 0;
  $('taskList').innerHTML = visible.map((task) => `
    <article class="task-card ${task.status === 'completed' ? 'completed' : ''}">
      <button type="button" class="check ${task.status === 'completed' ? 'done' : ''}"
        data-toggle-task="${task.id}"
        aria-label="${task.status === 'completed' ? 'Mark as pending' : 'Mark as completed'}: ${escapeHtml(task.title)}">✓</button>
      <div class="task-body">
        <p class="task-title">${escapeHtml(task.title)}</p>
        ${task.notes ? `<p class="task-notes">${escapeHtml(task.notes)}</p>` : ''}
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
    const shown = dayTasks.slice(0, 3);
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
        ${shown.map((t) => `<span class="cal-task ${t.status === 'completed' ? 'done' : ''}"
          style="background:${subjectColor(t.subject)}">${escapeHtml(t.title)}</span>`).join('')}
        ${dayTasks.length > 3 ? `<span class="cal-more">+${dayTasks.length - 3} more</span>` : ''}
      </button>`;
  }).join('');

  const selected = filterTasks(
    state.tasks.filter((t) => t.dueDate === state.selectedDate),
    { sort: 'priority', today }
  );
  $('selectedDateTitle').textContent = `Tasks on ${formatDate(state.selectedDate)}`;
  $('selectedDateTasks').innerHTML = selected.length
    ? selected.map((task) => miniItem(task, today)).join('')
    : '<p class="muted">No tasks on this day. Click “Add for this day” to plan one.</p>';
}

function renderProgress(today) {
  const stats = computeStats(state.tasks, today);
  const circumference = 2 * Math.PI * 52;
  $('ringFill').style.strokeDasharray = String(circumference);
  $('ringFill').style.strokeDashoffset = String(circumference * (1 - stats.percent / 100));
  $('ringPercent').textContent = `${stats.percent}%`;
  $('ringMessage').textContent = stats.total === 0
    ? 'No tasks yet.'
    : `${stats.completed} completed · ${stats.pending} still to do.`;

  const days = Array.from({ length: 7 }, (_, i) => addDays(today, i - 6));
  const counts = days.map((day) => state.tasks
    .filter((t) => t.status === 'completed' && t.completedAt === day).length);
  const max = Math.max(1, ...counts);
  $('weekChart').innerHTML = days.map((day, i) => `
    <div class="week-col">
      <span class="week-count">${counts[i] || ''}</span>
      <div class="week-bar" style="height:${Math.max(6, (counts[i] / max) * 96)}px"></div>
      <small>${parseDateStr(day).toLocaleDateString(undefined, { weekday: 'short' })}</small>
    </div>`).join('');

  const subjects = subjectStats(state.tasks);
  const best = [...subjects].sort((a, b) => b.percent - a.percent)[0];
  const insights = [];
  if (stats.overdue > 0) insights.push(`⚠️ You have <strong>${stats.overdue} overdue</strong> task${stats.overdue > 1 ? 's' : ''}. Start with the oldest one — finishing it will feel great.`);
  if (stats.dueToday > 0) insights.push(`📌 <strong>${stats.dueToday}</strong> task${stats.dueToday > 1 ? 's are' : ' is'} due today.`);
  if (best && best.total > 0) insights.push(`🏆 Your strongest subject is <strong>${escapeHtml(best.subject)}</strong> at ${best.percent}% complete.`);
  if (!insights.length) insights.push('🌱 Add tasks and complete them to unlock insights here.');
  $('insights').innerHTML = insights.map((text) => `<div class="insight">${text}</div>`).join('');
  $('subjectReport').innerHTML = subjectProgressHtml();
}

/* ================= 4) Actions + events ================= */

let toastTimer = null;
function toast(message) {
  const el = $('toast');
  el.textContent = message;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 2600);
}

function switchView(view) {
  state.view = view;
  render();
  window.scrollTo({ top: 0, behavior: 'smooth' });
}

function openTaskModal(task = null, presetDate = null) {
  $('modalTitle').textContent = task ? 'Edit task' : 'Add task';
  $('saveTaskBtn').textContent = task ? 'Save changes' : 'Save task';
  $('taskId').value = task ? task.id : '';
  $('taskTitle').value = task ? task.title : '';
  $('taskSubject').value = task ? task.subject : '';
  $('taskDue').value = task ? task.dueDate : (presetDate || todayStr());
  $('taskPriority').value = task ? task.priority : 'medium';
  $('taskStatus').value = task ? task.status : 'pending';
  $('taskNotes').value = task ? (task.notes || '') : '';
  $('formError').textContent = '';
  $('modalBackdrop').hidden = false;
  setTimeout(() => $('taskTitle').focus(), 30);
}
function closeTaskModal() { $('modalBackdrop').hidden = true; }

function handleTaskSubmit(event) {
  event.preventDefault();
  const input = {
    title: $('taskTitle').value.trim(),
    subject: $('taskSubject').value.trim(),
    dueDate: $('taskDue').value,
    priority: $('taskPriority').value,
    status: $('taskStatus').value,
    notes: $('taskNotes').value.trim()
  };
  const error = validateTaskInput(input);
  if (error) { $('formError').textContent = error; return; }

  const id = $('taskId').value;
  if (id) {
    const task = state.tasks.find((t) => t.id === id);
    if (task) {
      const wasCompleted = task.status === 'completed';
      Object.assign(task, input);
      if (input.status === 'completed' && !wasCompleted) task.completedAt = todayStr();
      if (input.status !== 'completed') task.completedAt = null;
    }
    toast('Task updated ✓');
  } else {
    state.tasks.push({
      id: makeId(), ...input,
      createdAt: todayStr(),
      completedAt: input.status === 'completed' ? todayStr() : null
    });
    toast('Task added ✓');
  }
  saveTasks();
  closeTaskModal();
  render();
}

function toggleTask(id) {
  const task = state.tasks.find((t) => t.id === id);
  if (!task) return;
  if (task.status === 'completed') {
    task.status = 'pending';
    task.completedAt = null;
    toast('Marked as pending');
  } else {
    task.status = 'completed';
    task.completedAt = todayStr();
    toast('Nice work — task completed 🎉');
  }
  saveTasks();
  render();
}

function askDelete(id) {
  const task = state.tasks.find((t) => t.id === id);
  if (!task) return;
  state.pendingDeleteId = id;
  $('confirmText').textContent = `“${task.title}” (${task.subject}) will be removed permanently.`;
  $('confirmBackdrop').hidden = false;
}
function confirmDelete() {
  state.tasks = state.tasks.filter((t) => t.id !== state.pendingDeleteId);
  state.pendingDeleteId = null;
  $('confirmBackdrop').hidden = true;
  saveTasks();
  render();
  toast('Task deleted');
}

function exportTasks() {
  const blob = new Blob([JSON.stringify(state.tasks, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `studyflow-tasks-${todayStr()}.json`;
  link.click();
  URL.revokeObjectURL(url);
  toast('Backup downloaded ✓');
}

function importTasks(file) {
  const reader = new FileReader();
  reader.onload = () => {
    try {
      const parsed = JSON.parse(String(reader.result));
      if (!Array.isArray(parsed)) throw new Error('not a list');
      const clean = parsed.filter((t) => t && typeof t.title === 'string'
        && typeof t.subject === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(t.dueDate || ''));
      if (!clean.length) throw new Error('no valid tasks');
      state.tasks = clean.map((t) => ({
        id: typeof t.id === 'string' ? t.id : makeId(),
        title: t.title, subject: t.subject, dueDate: t.dueDate,
        priority: ['low', 'medium', 'high'].includes(t.priority) ? t.priority : 'medium',
        status: t.status === 'completed' ? 'completed' : 'pending',
        notes: typeof t.notes === 'string' ? t.notes : '',
        createdAt: typeof t.createdAt === 'string' ? t.createdAt : todayStr(),
        completedAt: typeof t.completedAt === 'string' ? t.completedAt : null
      }));
      saveTasks();
      render();
      toast(`Imported ${state.tasks.length} tasks ✓`);
    } catch {
      toast('That file is not a valid StudyFlow backup.');
    }
  };
  reader.readAsText(file);
}

function applyTheme(theme) {
  document.body.classList.toggle('dark', theme === 'dark');
  $('themeBtn').textContent = theme === 'dark' ? '☀️ Light mode' : '🌙 Dark mode';
  try { localStorage.setItem(THEME_KEY, theme); } catch { /* ignore */ }
}

function bindEvents() {
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.view));
  });
  document.querySelectorAll('[data-goto]').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.goto));
  });
  ['addTaskBtn', 'addTaskBtnSide', 'emptyAddBtn'].forEach((id) => {
    $(id).addEventListener('click', () => openTaskModal());
  });
  $('addForDateBtn').addEventListener('click', () => openTaskModal(null, state.selectedDate));
  $('closeModal').addEventListener('click', closeTaskModal);
  $('cancelModal').addEventListener('click', closeTaskModal);
  $('taskForm').addEventListener('submit', handleTaskSubmit);
  $('confirmCancel').addEventListener('click', () => { $('confirmBackdrop').hidden = true; });
  $('confirmDelete').addEventListener('click', confirmDelete);
  $('exportBtn').addEventListener('click', exportTasks);
  $('importFile').addEventListener('change', (e) => {
    if (e.target.files[0]) importTasks(e.target.files[0]);
    e.target.value = '';
  });
  $('themeBtn').addEventListener('click', () => {
    applyTheme(document.body.classList.contains('dark') ? 'light' : 'dark');
  });

  // Filters
  $('filterSearch').addEventListener('input', (e) => { state.filters.search = e.target.value; renderTasks(todayStr()); });
  $('globalSearch').addEventListener('input', (e) => {
    state.filters.search = e.target.value;
    $('filterSearch').value = e.target.value;
    if (state.view !== 'tasks') state.view = 'tasks';
    render();
  });
  $('filterStatus').addEventListener('change', (e) => { state.filters.status = e.target.value; renderTasks(todayStr()); });
  $('filterSubject').addEventListener('change', (e) => { state.filters.subject = e.target.value; render(); });
  $('filterPriority').addEventListener('change', (e) => { state.filters.priority = e.target.value; renderTasks(todayStr()); });
  $('sortBy').addEventListener('change', (e) => { state.filters.sort = e.target.value; renderTasks(todayStr()); });
  $('clearFilters').addEventListener('click', () => {
    state.filters = { search: '', status: 'all', subject: 'all', priority: 'all', sort: 'due' };
    $('filterSearch').value = ''; $('globalSearch').value = '';
    $('filterStatus').value = 'all'; $('filterPriority').value = 'all'; $('sortBy').value = 'due';
    render();
  });

  // Calendar navigation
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

  // One delegated listener handles every dynamic button (tasks, chips, calendar…)
  document.addEventListener('click', (event) => {
    const toggle = event.target.closest('[data-toggle-task]');
    if (toggle) { toggleTask(toggle.dataset.toggleTask); return; }
    const edit = event.target.closest('[data-edit-task]');
    if (edit) {
      const task = state.tasks.find((t) => t.id === edit.dataset.editTask);
      if (task) openTaskModal(task);
      return;
    }
    const del = event.target.closest('[data-delete-task]');
    if (del) { askDelete(del.dataset.deleteTask); return; }
    const chip = event.target.closest('[data-chip-subject]');
    if (chip) { state.filters.subject = chip.dataset.chipSubject; render(); return; }
    const subjectRow = event.target.closest('[data-subject]');
    if (subjectRow) {
      state.filters.subject = subjectRow.dataset.subject;
      switchView('tasks');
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
    }
    if (event.key === 'Enter' && event.target.matches?.('[data-edit-task]')) {
      const task = state.tasks.find((t) => t.id === event.target.dataset.editTask);
      if (task) openTaskModal(task);
    }
  });
  [$('modalBackdrop'), $('confirmBackdrop')].forEach((backdrop) => {
    backdrop.addEventListener('click', (event) => {
      if (event.target === backdrop) backdrop.hidden = true;
    });
  });
}

/* ================= 5) Start ================= */

if (typeof document !== 'undefined' && document.getElementById('taskList')) {
  state.tasks = loadTasks();
  let savedTheme = 'light';
  try { savedTheme = localStorage.getItem(THEME_KEY) || 'light'; } catch { /* ignore */ }
  bindEvents();
  applyTheme(savedTheme);
  render();
}

/* Exported only for the Node.js tests in /tests — browsers ignore this. */
if (typeof module !== 'undefined' && module.exports) {
  module.exports = {
    toDateStr, todayStr, addDays, dayDiff, relativeDueLabel, escapeHtml,
    subjectColor, isOverdue, computeStats, subjectStats, filterTasks,
    calendarDays, validateTaskInput, seedTasks
  };
}
