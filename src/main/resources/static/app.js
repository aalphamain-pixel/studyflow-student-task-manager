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
const lucide = (paths) => `<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`;
const ICONS = {
  book: lucide('<path d="M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20"/>'),
  check: lucide('<circle cx="12" cy="12" r="10"/><path d="m9 12 2 2 4-4"/>'),
  clock: lucide('<circle cx="12" cy="12" r="10"/><path d="M12 6v6l4 2"/>'),
  alert: lucide('<path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z"/><path d="M12 9v4"/><path d="M12 17h.01"/>'),
  moon: lucide('<path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/>'),
  sun: lucide('<circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/>'),
  plus: lucide('<path d="M5 12h14"/><path d="M12 5v14"/>'),
  pencil: lucide('<path d="M17 3a2.85 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5Z"/>'),
  trash: lucide('<path d="M3 6h18"/><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6"/><path d="M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>'),
  undo: lucide('<path d="M3 7v6h6"/><path d="M21 17a9 9 0 0 0-9-9 9 9 0 0 0-6 2.3L3 13"/>'),
  wave: lucide('<path d="M7 11.5V14a5 5 0 0 0 5 5h1a5 5 0 0 0 5-5v-1.5"/><path d="M7 11.5a1.5 1.5 0 0 1 3 0V6a1.5 1.5 0 0 1 3 0v5"/>')
};
function setBusy(btn, busy, busyText) {
  if (!btn) return;
  if (busy) { btn.dataset.label = btn.innerHTML; btn.disabled = true; btn.setAttribute('aria-busy','true'); if (busyText) btn.textContent = busyText; }
  else { btn.disabled = false; btn.removeAttribute('aria-busy'); if (btn.dataset.label) btn.innerHTML = btn.dataset.label; }
}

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
  confirmAction: null,
  portal: { marks: null, documents: [], myAttendance: null, myAssignments: [],
            overview: null, roster: [], attendanceSummary: [], assignments: [],
            teacherMarks: [], attendanceDate: null, attendanceEntries: {},
            openAssignmentId: null, myClasses: [], announcements: [],
            teacherClasses: [], teacherAnnouncements: [], analytics: null,
            gradingBands: [], notifications: { unreadCount: 0, items: [] },
            adminTeachers: [] }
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
  loadNotifications().catch(() => {});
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

const VIEW_TITLES = { dashboard: 'Dashboard', tasks: 'All tasks', calendar: 'Calendar', progress: 'Progress', ai: 'AI Assistant', student: 'Student', teacher: 'Teacher', admin: 'Admin', questionbank: 'Question Bank' };

// Each role sees only its own pages (plus shared Home / AI / Question Bank).
const ROLE_VIEWS = {
  STUDENT: ['dashboard', 'tasks', 'calendar', 'progress', 'ai', 'questionbank', 'student'],
  TEACHER: ['dashboard', 'teacher', 'ai', 'questionbank'],
  ADMIN: ['dashboard', 'admin', 'ai', 'questionbank']
};
// First page after login/register: the role's own portal.
function landingView() {
  const role = (state.student && state.student.role) || 'STUDENT';
  return role === 'TEACHER' ? 'teacher' : role === 'ADMIN' ? 'admin' : 'student';
}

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
  const role = (state.student && state.student.role) || 'STUDENT';
  // Role-relevant navigation only: students see student tools, teachers see
  // teacher tools, admin sees admin tools. Shared: Home, AI, Question Bank.
  $('navStudent').hidden = role !== 'STUDENT';
  $('navTeacher').hidden = role !== 'TEACHER';
  $('navAdmin').hidden = role !== 'ADMIN';
  $('bottomStudent').hidden = role !== 'STUDENT';
  $('bottomTeacher').hidden = role !== 'TEACHER';
  $('bottomAdmin').hidden = role !== 'ADMIN';
  const allowedViews = ROLE_VIEWS[role] || ROLE_VIEWS.STUDENT;
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.hidden = !allowedViews.includes(btn.dataset.view);
  });
  document.querySelectorAll('[data-bottom-view]').forEach((btn) => {
    btn.hidden = !allowedViews.includes(btn.dataset.bottomView);
  });
  document.querySelectorAll('[data-more-view]').forEach((btn) => {
    btn.hidden = !allowedViews.includes(btn.dataset.moreView);
  });
  const studentTools = role === 'STUDENT';
  $('moreSubjectsBtn').hidden = !studentTools;
  $('moreExportBtn').hidden = !studentTools;
  $('addTaskBtnSide').hidden = !studentTools;
  $('addTaskBtn').hidden = !studentTools;
  $('fabAddTask').hidden = !studentTools;
  document.querySelector('.sidebar-section').hidden = !studentTools;
  document.querySelector('.backup-row').hidden = !studentTools;
  $('bottomNav').hidden = !state.student;
  document.querySelectorAll('[data-bottom-view]').forEach((btn) => {
    const on = btn.dataset.bottomView === state.view; btn.classList.toggle('active', on); if (on) btn.setAttribute('aria-current','page'); else btn.removeAttribute('aria-current');
  });
  const unread = state.portal.notifications.unreadCount || 0;
  $('bellCount').hidden = unread === 0;
  $('bellCount').textContent = unread > 99 ? '99+' : String(unread);
  document.querySelectorAll('.nav-item').forEach((btn) => {
    const on = btn.dataset.view === state.view; btn.classList.toggle('active', on); if (on) btn.setAttribute('aria-current','page'); else btn.removeAttribute('aria-current');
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

  const prevSubject = $('taskSubject').value;
  $('taskSubject').innerHTML = state.subjects
    .map((s) => `<option value="${s.id}">${escapeHtml(s.name)}</option>`).join('');
  if (prevSubject && state.subjects.some((s) => String(s.id) === String(prevSubject))) {
    $('taskSubject').value = prevSubject;
  }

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

async function loadInsights() {
  if (!state.token) return;
  $('insightsBox').innerHTML = '<p class="muted">Loading your real marks, tasks and mock results…</p>';
  try {
    const d = await api('/api/insights/me');
    $('streakBadge').textContent = `Streak ${d.streakDays} day${d.streakDays === 1 ? '' : 's'}`;
    const subj = (d.subjects || []).map((x) => `<div class="mini-item wrap"><div class="grow"><strong>${escapeHtml(x.subject)}</strong> <small>${x.averagePercent}% · ${escapeHtml(x.level)}</small></div></div>`).join('');
    const badges = (d.badges || []).map((b) => `<span class="pill ${b.earned ? 'low' : 'medium'}" title="${escapeHtml(b.how)}">${b.earned ? '★ ' : ''}${escapeHtml(b.name)}</span>`).join(' ');
    $('insightsBox').innerHTML = (subj || '<p class="muted">Add marks in Student tab for weakness analysis.</p>')
      + `<p class="muted">Pending ${d.pendingTasks} · Overdue ${d.overdueTasks} · Completed ${d.completedTasks} · Mock average ${d.quizAveragePercent}% (${d.quizAttempts} attempts)</p>`
      + (d.recommendations || []).map((r) => `<div class="mini-item wrap"><div class="grow">${escapeHtml(r)}</div></div>`).join('')
      + `<div class="row wrap">${badges}</div><p class="muted">${escapeHtml(d.basedOn || '')}</p>`;
  } catch (e) { $('insightsBox').innerHTML = '<p class="muted">Insights unavailable right now.</p>'; }
}
function renderDashboard(today) {
  loadInsights();
  const d = state.dashboard;
  if (!d) return;
  const cards = [
    ['book', d.totalTasks, 'Total tasks'],
    ['check', d.completedTasks, 'Completed'],
    ['clock', d.pendingTasks, 'Pending'],
    ['alert', d.overdueTasks, 'Overdue']
  ];
  $('statsGrid').innerHTML = cards.map(([icon, value, label]) => `
    <article class="card stat-card">
      <div class="stat-icon" aria-hidden="true">${ICONS[icon] || icon}</div>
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

  const icons = { ACCOUNT: ICONS.wave, SUBJECT: ICONS.book, TASK_CREATED: ICONS.plus, TASK_UPDATED: ICONS.pencil, TASK_COMPLETED: ICONS.check, TASK_REOPENED: ICONS.undo, TASK_DELETED: ICONS.trash };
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
        aria-label="${task.status === 'COMPLETED' ? 'Mark as pending' : 'Mark as completed'}: ${escapeHtml(task.title)}"></button>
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
  if (d.overdueTasks > 0) insights.push(` You have <strong>${d.overdueTasks} overdue</strong> task${d.overdueTasks > 1 ? 's' : ''}. Start with the oldest one — finishing it will feel great.`);
  if (d.dueToday > 0) insights.push(` <strong>${d.dueToday}</strong> task${d.dueToday > 1 ? 's are' : ' is'} due today.`);
  if (best && best.total > 0) insights.push(` Your strongest subject is <strong>${escapeHtml(best.subjectName)}</strong> at ${best.percent}% complete.`);
  if (!insights.length) insights.push(' Add tasks and complete them to unlock insights here.');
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
  const role = (state.student && state.student.role) || 'STUDENT';
  if (state.student && !(ROLE_VIEWS[role] || ROLE_VIEWS.STUDENT).includes(view)) {
    view = landingView();
  }
  state.view = view;
  render();
  window.scrollTo({ top: 0, behavior: 'smooth' });
  if (view === 'student') loadStudentPortal().catch((e) => toast(e.message));
  if (view === 'teacher') loadTeacherPortal().catch((e) => toast(e.message));
  if (view === 'admin') loadAdmin().catch((e) => toast(e.message));
  if (view === 'questionbank') loadQuestionBank().catch((e) => toast(e.message));
  loadNotifications().catch(() => {});
}

/* ================= AI Assistant ================= */

// AI text is plain/markdown-ish. Escape HTML first (never trust AI output),
// then add simple formatting: **bold**, bullet lines and paragraphs.
function aiTextHtml(text) {
  // Diagram code blocks (``` ... ```) render as a picture-style box.
  const parts = String(text || '').split(/```(?:\w+)?\n?/);
  return parts.map((part, i) => {
    if (i % 2 === 1) {
      return '<pre class="ai-diagram" aria-label="Diagram">' + escapeHtml(part.replace(/\n$/, '')) + '</pre>';
    }
    return aiTextHtmlPlain(part);
  }).join('');
}

function aiTextHtmlPlain(text) {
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
  badge.textContent = aiPowered ? ' AI powered' : 'Smart rules';
}

let lastAiQuestion = '';
let lastAiAnswer = '';
let aiPhotoFile = null;

function setAiPhoto(file) {
  aiPhotoFile = file || null;
  const preview = $('aiPhotoPreview');
  if (!aiPhotoFile) {
    preview.hidden = true;
    $('aiPhotoImg').hidden = true;
    $('aiPhotoImg').removeAttribute('src');
    $('aiPhotoInput').value = '';
    return;
  }
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(aiPhotoFile.type)) {
    toast('Only PNG, JPG or WebP photos are supported.');
    aiPhotoFile = null;
    preview.hidden = true;
    $('aiPhotoImg').hidden = true;
    $('aiPhotoImg').removeAttribute('src');
    $('aiPhotoInput').value = '';
    return;
  }
  if (aiPhotoFile.size > 5 * 1024 * 1024) {
    toast('Photo is too large. Please choose a photo under 5 MB.');
    aiPhotoFile = null;
    preview.hidden = true;
    $('aiPhotoImg').hidden = true;
    $('aiPhotoImg').removeAttribute('src');
    $('aiPhotoInput').value = '';
    return;
  }
  $('aiPhotoImg').src = URL.createObjectURL(aiPhotoFile);
  $('aiPhotoImg').hidden = false;
  $('aiPhotoName').textContent = aiPhotoFile.name
    + ' — tap Ask AI and the AI will explain this photo. '
    + 'You can also type a question about it (optional).';
  preview.hidden = false;
}

async function askAi() {
  const question = $('aiQuestion').value.trim();
  if (!question && !aiPhotoFile) {
    toast('Please type your doubt, or upload a photo.');
    $('aiQuestion').focus();
    return;
  }
  await withAiLoading($('aiAskBtn'), aiPhotoFile ? 'Reading photo…' : 'Thinking…', async () => {
    let data;
    if (aiPhotoFile) {
      const form = new FormData();
      form.append('file', aiPhotoFile);
      if (question) form.append('question', question);
      const response = await fetch('/api/ai/explain-image', {
        method: 'POST',
        headers: state.token ? { Authorization: `Bearer ${state.token}` } : {},
        body: form
      });
      data = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(data.error || 'Photo explanation failed. Please try again.');
    } else {
      data = await api('/api/ai/ask', {
        method: 'POST',
        body: JSON.stringify({ question, previousQuestion: lastAiQuestion || null, previousAnswer: lastAiAnswer || null })
      });
    }
    const box = $('aiAnswer');
    box.innerHTML = aiTextHtml(data.answer);
    box.hidden = false;
    $('aiSpeakActions').hidden = false;
    showAiBadge('aiAskBadge', data.aiPowered);
    lastAiQuestion = question || 'Explain this photo';
    lastAiAnswer = data.answer;
  });
}

function askAiWithDiagram() {
  const box = $('aiQuestion');
  const question = box.value.trim();
  if (!question && !aiPhotoFile) {
    toast('Type your doubt first, then tap Show diagram.');
    box.focus();
    return;
  }
  if (!/diagram|picture|flowchart|draw/i.test(question)) {
    box.value = (question ? question + ' ' : '')
      + 'Explain with a simple diagram picture.';
  }
  askAi();
}

/* Voice: browser Web Speech API (free, no key). Recognition works in
   Chrome/Android; unsupported browsers get a clear message and typing
   still works. Answer read-aloud uses speechSynthesis. */
let aiRecognition = null;
let aiListening = false;
let aiVoiceWanted = false;      // true until user taps stop / long silence
let aiVoiceSilenceTimer = null;
let aiVoiceBase = '';           // text already in box before speaking
let aiVoiceFinal = '';          // finalised speech, kept across restarts

function setVoiceStatus(text) {
  const el = $('aiVoiceStatus');
  el.textContent = text || '';
  el.hidden = !text;
}

function setMicListening(on) {
  aiListening = on;
  const btn = $('aiMicBtn');
  btn.classList.toggle('listening', on);
  btn.setAttribute('aria-pressed', on ? 'true' : 'false');
  $('aiMicLabel').textContent = on ? 'Listening… tap to stop' : 'Speak';
}

function armVoiceSilenceTimer() {
  clearTimeout(aiVoiceSilenceTimer);
  // Keep listening through normal pauses; stop only after ~15s of silence.
  aiVoiceSilenceTimer = setTimeout(() => {
    if (!aiVoiceWanted) return;
    aiVoiceWanted = false;
    if (aiRecognition) { try { aiRecognition.stop(); } catch (e) { /* already stopped */ } }
    setVoiceStatus('Stopped after silence. Check your doubt, then tap Ask AI — or tap Speak to continue.');
  }, 15000);
}

function toggleVoiceInput() {
  if (aiVoiceWanted && aiRecognition) {
    aiVoiceWanted = false;
    clearTimeout(aiVoiceSilenceTimer);
    try { aiRecognition.stop(); } catch (e) { /* already stopped */ }
    return;
  }
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!Recognition) {
    setVoiceStatus('Voice typing is not supported in this browser. Please type your doubt, or open StudyFlow in Chrome.');
    toast('Voice not supported in this browser. Typing works.');
    return;
  }
  const recognition = new Recognition();
  aiRecognition = recognition;
  recognition.lang = $('aiVoiceLang').value || 'en-IN';
  recognition.interimResults = true;
  recognition.continuous = true;   // do not stop after first pause
  recognition.maxAlternatives = 1;
  const box = $('aiQuestion');
  aiVoiceBase = box.value.trim() ? box.value.trim() + ' ' : '';
  aiVoiceFinal = '';
  aiVoiceWanted = true;
  recognition.onstart = () => {
    setMicListening(true);
    setVoiceStatus('Listening… speak now. Small pauses are okay — tap Speak again when finished.');
    armVoiceSilenceTimer();
  };
  recognition.onresult = (event) => {
    let interim = '';
    for (let i = event.resultIndex; i < event.results.length; i++) {
      const text = event.results[i][0].transcript;
      if (event.results[i].isFinal) aiVoiceFinal += text;
      else interim += text;
    }
    box.value = (aiVoiceBase + aiVoiceFinal + interim).slice(0, 1000);
    armVoiceSilenceTimer();   // speech heard: restart the 15s silence window
  };
  recognition.onerror = (event) => {
    if (event.error === 'not-allowed' || event.error === 'service-not-allowed'
        || event.error === 'audio-capture') {
      aiVoiceWanted = false;
      clearTimeout(aiVoiceSilenceTimer);
      setMicListening(false);
      setVoiceStatus('Microphone permission denied. Allow microphone for this site, or type your doubt.');
    }
    // 'no-speech' / 'aborted' / 'network': browser ends the session, but
    // onend below restarts it while the user still wants to speak.
  };
  recognition.onend = () => {
    if (aiVoiceWanted) {
      // Browser stopped after a pause — restart and keep the transcript.
      setTimeout(() => {
        if (!aiVoiceWanted) return;
        try { recognition.start(); } catch (e) { /* next onend retries */ }
      }, 250);
      return;
    }
    clearTimeout(aiVoiceSilenceTimer);
    setMicListening(false);
    aiRecognition = null;
    if (box.value.trim()) setVoiceStatus('Got it. Check your doubt, then tap Ask AI.');
    box.focus();
  };
  try { recognition.start(); } catch (e) {
    aiVoiceWanted = false;
    setMicListening(false);
    setVoiceStatus('Voice typing could not start. Please type your doubt.');
  }
}

function speakAiAnswer() {
  if (!('speechSynthesis' in window)) {
    toast('Listening is not supported in this browser.');
    return;
  }
  const text = (lastAiAnswer || $('aiAnswer').textContent || '')
    .replace(/```[\s\S]*?```/g, ' ')   // do not read the text diagram aloud
    .replace(/[*#`>]/g, '').trim();
  if (!text) { toast('Ask a doubt first.'); return; }
  window.speechSynthesis.cancel();
  const utterance = new SpeechSynthesisUtterance(text);
  utterance.lang = $('aiVoiceLang').value || 'en-IN';
  utterance.rate = 0.95;
  utterance.onend = utterance.onerror = () => { $('aiStopSpeakBtn').hidden = true; };
  $('aiStopSpeakBtn').hidden = false;
  window.speechSynthesis.speak(utterance);
}

function stopSpeaking() {
  if ('speechSynthesis' in window) window.speechSynthesis.cancel();
  $('aiStopSpeakBtn').hidden = true;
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
    toast('Your study plan is ready');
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
  document.body.classList.remove('app-visible');
  $('authError').textContent = errorMessage;
}
function showApp() {
  $('authScreen').hidden = true;
  $('appShell').hidden = false;
  document.body.classList.add('app-visible');
  $('bottomNav').hidden = false;
}
function clearSession() {
  $('bottomNav').hidden = true;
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
  $('tabLogin').setAttribute('aria-selected', String(!registering));
  $('tabRegister').setAttribute('aria-selected', String(registering));
  $('authNameRow').hidden = !registering;
  $('authRoleRow').hidden = !registering;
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
  if ($('authSubmit').disabled) return;
  setBusy($('authSubmit'), true, state.authMode === 'register' ? 'Creating account…' : 'Logging in…');
  $('authError').textContent = '';
  const email = $('authEmail').value.trim();
  const password = $('authPassword').value;
  try {
    const data = state.authMode === 'register'
      ? await api('/api/auth/register', {
          method: 'POST',
          body: JSON.stringify({ name: $('authName').value.trim(), email, password, role: $('authRole').value })
        })
      : await api('/api/auth/login', {
          method: 'POST',
          body: JSON.stringify({ email, password })
        });
    saveSession(data);
    showApp();
    await refreshAll();
    switchView(landingView());
    toast(state.authMode === 'register'
      ? `Welcome to StudyFlow, ${data.student.name}!`
      : `Welcome back, ${data.student.name}!`);
  } catch (error) {
    $('authError').textContent = error.message;
  } finally { setBusy($('authSubmit'), false); setAuthMode(state.authMode); }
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
  if ($('saveTaskBtn').disabled) return;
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
  setBusy($('saveTaskBtn'), true, 'Saving…');
  try {
    if (id) {
      await api(`/api/tasks/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Task updated');
    } else {
      await api('/api/tasks', { method: 'POST', body: JSON.stringify(payload) });
      toast('Task added');
    }
    closeTaskModal();
    await refreshAll();
  } catch (error) {
    $('formError').textContent = error.message;
  } finally { setBusy($('saveTaskBtn'), false); }
}

async function toggleTask(id) {
  try {
    const updated = await api(`/api/tasks/${id}/toggle`, { method: 'PATCH' });
    toast(updated.status === 'COMPLETED' ? 'Nice work — task completed' : 'Marked as pending');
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
  if ($('saveSubjectBtn').disabled) return;
  const id = $('subjectId').value;
  const payload = { name: $('subjectName').value.trim(), color: $('subjectColor').value };
  if (!payload.name) { $('subjectError').textContent = 'Please enter a subject name.'; return; }
  setBusy($('saveSubjectBtn'), true, 'Saving…');
  try {
    if (id) {
      await api(`/api/subjects/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Subject updated');
    } else {
      await api('/api/subjects', { method: 'POST', body: JSON.stringify(payload) });
      toast('Subject added');
    }
    resetSubjectForm();
    await refreshAll();
  } catch (error) {
    $('subjectError').textContent = error.message;
  } finally { setBusy($('saveSubjectBtn'), false); }
}

async function addSampleTasks() {
  if (!state.subjects.length) { toast('Add a subject first.'); return; }
  const today = todayStr();
  const byName = (name) => state.subjects.find((s) => s.name === name) || state.subjects[0];
  const samples = [
    ['Finish assignment', 'Computer Science', 0, 'HIGH', 'Chapter questions'],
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
    toast('Sample tasks added — make them yours!');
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
  toast('Backup downloaded');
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
    toast(`Imported ${count} tasks`);
  } catch (error) {
    toast(error.message || 'Import failed. Please check the file.');
  }
}

function applyTheme(theme) {
  document.body.classList.toggle('dark', theme === 'dark');
  $('themeBtn').innerHTML = (theme === 'dark' ? ICONS.sun + ' Light mode' : ICONS.moon + ' Dark mode');
  const mt = $('moreThemeBtn'); if (mt) mt.innerHTML = (theme === 'dark' ? ICONS.sun + ' Light mode' : ICONS.moon + ' Dark mode');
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
  $('collectorDiscoverBtn').addEventListener('click', async () => {
    try {
      toast('Discovering official papers…');
      const probes = await api('/api/admin/collector/discover', { method: 'POST', body: JSON.stringify({}) });
      $('collectorProbeBox').innerHTML = probes.map((s) =>
        `<div class="mini-item wrap"><div class="grow"><strong>${escapeHtml(s.board)}</strong>
         <small>${escapeHtml(s.officialUrl)}</small><div class="muted">${escapeHtml(s.detail)}</div></div>
         <span class="pill">${s.accessible ? 'Accessible' : 'Unavailable'} · +${s.discovered}</span></div>`).join('');
      collectorPage = 0;
      await loadCollector();
    } catch (e) { toast(e.message); }
  });
  $('adminFixLoadBtn').addEventListener('click', () => adminFixLoad().catch((e) => toast(e.message)));
  $('adminFixSaveBtn').addEventListener('click', () => adminFixSave().catch((e) => toast(e.message)));
  $('adminFixDeleteBtn').addEventListener('click', () => adminFixDelete().catch((e) => toast(e.message)));
  $('collectorRefreshBtn').addEventListener('click', () => { collectorPage = 0; loadCollector().catch((e) => toast(e.message)); });
  $('collectorPrevBtn').addEventListener('click', () => { collectorPage = Math.max(0, collectorPage - 1); loadCollector().catch((e) => toast(e.message)); });
  $('collectorNextBtn').addEventListener('click', () => { collectorPage += 1; loadCollector().catch((e) => toast(e.message)); });
  $('tabLogin').addEventListener('click', () => setAuthMode('login'));
  $('tabRegister').addEventListener('click', () => setAuthMode('register'));
  document.querySelectorAll('[data-auth-role]').forEach((card) => {
    card.addEventListener('click', () => {
      $('authRole').value = card.dataset.authRole;
      document.querySelectorAll('[data-auth-role]').forEach((c) => {
        const selected = c === card;
        c.classList.toggle('selected', selected);
        c.setAttribute('aria-pressed', String(selected));
      });
    });
  });
  $('authForm').addEventListener('submit', handleAuthSubmit);
  $('forgotPasswordBtn').addEventListener('click', async () => {
    const email = $('authEmail').value.trim();
    if (!email) { $('authError').textContent = 'Please enter your email first, then tap Forgot password.'; return; }
    try {
      const data = await api('/api/auth/forgot-password', { method: 'POST', body: JSON.stringify({ email }) });
      $('authError').textContent = data.message;
    } catch (err) { $('authError').textContent = err.message; }
  });
  const resetToken = new URLSearchParams(location.search).get('resetToken');
  if (resetToken) { $('resetForm').hidden = false; $('authTitle').textContent = 'Set a new password'; }
  $('resetForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    try {
      const data = await api('/api/auth/reset-password', {
        method: 'POST',
        body: JSON.stringify({ token: resetToken, newPassword: $('resetNewPassword').value })
      });
      $('resetError').textContent = data.message;
      $('resetForm').hidden = true;
      history.replaceState({}, '', location.pathname);
    } catch (err) { $('resetError').textContent = err.message; }
  });
  $('logoutBtn').addEventListener('click', logout);

  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.view));
  });
  document.querySelectorAll('[data-goto]').forEach((btn) => {
    btn.addEventListener('click', () => switchView(btn.dataset.goto));
  });
  ['addTaskBtn', 'addTaskBtnSide', 'emptyAddBtn', 'fabAddTask'].forEach((id) => {
    $(id).addEventListener('click', () => openTaskModal());
  });
  $('sampleTasksBtn').addEventListener('click', addSampleTasks);
  $('addForDateBtn').addEventListener('click', () => openTaskModal(null, state.selectedDate));
  $('closeModal').addEventListener('click', closeTaskModal);
  $('cancelModal').addEventListener('click', closeTaskModal);
  $('taskForm').addEventListener('submit', handleTaskSubmit);

  $('manageSubjectsBtn').addEventListener('click', openSubjectsModal);
  $('closeSubjects').addEventListener('click', () => { $('subjectsBackdrop').hidden = true; });
  const privacyBtn = $('privacyBtn'); if (privacyBtn) privacyBtn.addEventListener('click', () => { $('privacyBackdrop').hidden = false; });
  const closePrivacy = $('closePrivacy'); if (closePrivacy) closePrivacy.addEventListener('click', () => { $('privacyBackdrop').hidden = true; });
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
  $('aiPhotoBtn').addEventListener('click', () => $('aiPhotoInput').click());
  $('aiPhotoInput').addEventListener('change', (e) => setAiPhoto(e.target.files[0] || null));
  $('aiPhotoRemoveBtn').addEventListener('click', () => setAiPhoto(null));
  $('aiDiagramBtn').addEventListener('click', askAiWithDiagram);
  $('aiMicBtn').addEventListener('click', toggleVoiceInput);
  $('aiSpeakBtn').addEventListener('click', speakAiAnswer);
  $('aiStopSpeakBtn').addEventListener('click', stopSpeaking);
  $('aiQuestion').addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) askAi();
  });
  $('aiPlanBtn').addEventListener('click', makeStudyPlan);
  $('aiTipsBtn').addEventListener('click', loadSuggestions);
  $('aiExamDate').min = addDays(todayStr(), 1);

  bindPortalEvents();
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

  [$('modalBackdrop'), $('confirmBackdrop'), $('subjectsBackdrop'), $('privacyBackdrop')].forEach((backdrop) => {
    backdrop.addEventListener('click', (event) => {
      if (event.target === backdrop) backdrop.hidden = true;
    });
  });
}

/* ================= Student + Teacher portal ================= */

function statCard(icon, value, label) {
  return `<article class="card stat-card"><div class="stat-icon" aria-hidden="true">${ICONS[icon] || icon}</div>
    <p class="stat-value">${escapeHtml(value)}</p><p class="stat-label">${escapeHtml(label)}</p></article>`;
}
function fmtNum(n) {
  const v = Number(n);
  return Number.isInteger(v) ? String(v) : v.toFixed(1);
}
function emptyRow(cols, text) {
  return `<tr><td colspan="${cols}" class="muted">${escapeHtml(text)}</td></tr>`;
}

/* ---------- Student tab ---------- */

async function loadStudentPortal() {
  const [marks, documents, attendance, assignments, myClasses, announcements, grading] =
    await Promise.all([
      api('/api/student/marks'),
      api('/api/student/documents'),
      api('/api/student/attendance'),
      api('/api/student/assignments'),
      api('/api/student/classes'),
      api('/api/student/announcements'),
      api('/api/student/grading-config')
    ]);
  state.portal.marks = marks;
  state.portal.documents = documents;
  state.portal.myAttendance = attendance;
  state.portal.myAssignments = assignments;
  state.portal.myClasses = myClasses;
  state.portal.announcements = announcements;
  state.portal.gradingBands = grading.bands;
  renderStudentPortal();
}

function renderStudentPortal() {
  const { marks, documents, myAttendance, myAssignments } = state.portal;
  if (!marks) return;
  const cgpa = marks.marks.length ? marks.cgpa.toFixed(2) : '—';
  $('cgpaBadge').textContent = `CGPA ${cgpa}`;
  $('studentStats').innerHTML = [
    statCard('', cgpa, 'Overall CGPA'),
    statCard('', String(marks.marks.length), 'Subjects with marks'),
    statCard('', myAttendance && myAttendance.linked ? `${myAttendance.percent}%` : '—', 'My attendance'),
    statCard('', String(documents.length), 'Saved documents')
  ].join('');

  $('semesterGpas').innerHTML = marks.semesterGpas.length
    ? marks.semesterGpas.map((s) =>
        `<span class="chip">Semester ${s.semester} GPA <strong>${s.gpa.toFixed(2)}</strong></span>`).join('')
    : '';

  $('marksTable').innerHTML = `
    <thead><tr><th>Subject</th><th>Sem</th><th>Internal</th><th>Marks</th><th>%</th>
    <th>Grade pts</th><th>Credits</th><th></th></tr></thead>
    <tbody>${marks.marks.length ? marks.marks.map((m) => `
      <tr>
        <td data-label="Subject"><strong>${escapeHtml(m.subjectName)}</strong>
          ${m.enteredByTeacher ? ' <span class="pill today">Teacher</span>' : ''}</td>
        <td data-label="Sem">${m.semester}</td>
        <td data-label="Internal">${m.internalMarks == null ? '—' : fmtNum(m.internalMarks)}</td>
        <td data-label="Marks">${fmtNum(m.marksObtained)} / ${fmtNum(m.totalMarks)}</td>
        <td data-label="%">${m.percentage}%</td>
        <td data-label="Grade pts">${m.gradePoints}</td>
        <td data-label="Credits">${fmtNum(m.credits)}</td>
        <td>${m.enteredByTeacher ? '<span class="muted">Published by teacher</span>' : `<div class="row-actions">
          <button class="small-btn" type="button" data-edit-mark="${m.id}">Edit</button>
          <button class="small-btn danger" type="button" data-delete-mark="${m.id}">Delete</button>
        </div>`}</td>
      </tr>`).join('') : emptyRow(8, 'No marks yet. Add your first subject marks above.')}
    </tbody>`;
  renderGradingBands();
  renderMyClasses();

  $('docList').innerHTML = documents.length ? documents.map((d) => `
    <div class="mini-item">
      <span class="doc-icon" aria-hidden="true">${d.contentType === 'application/pdf' ? '' : ''}</span>
      <div class="grow"><strong>${escapeHtml(d.name)}</strong>
        <small>${(d.sizeBytes / 1024).toFixed(0)} KB · ${formatDate(d.createdAt.slice(0, 10))}</small></div>
      <button class="small-btn" type="button" data-view-doc="${d.id}">View</button>
      <button class="small-btn danger" type="button" data-delete-doc="${d.id}">Delete</button>
    </div>`).join('')
    : '<p class="muted">No documents yet. Upload your marksheet copy above.</p>';

  if (myAttendance && myAttendance.linked) {
    $('myAttendanceBadge').textContent = `${myAttendance.percent}%`;
    $('myAttendanceBox').innerHTML = `
      <p><strong>${myAttendance.presentDays}</strong> present out of <strong>${myAttendance.totalDays}</strong> days
      ${myAttendance.percent < 75 && myAttendance.totalDays ? '— <span class="pill overdue">Below 75% — be careful!</span>' : ''}</p>
      <div class="mini-list">${myAttendance.recentDays.slice(0, 10).map((d) => `
        <div class="mini-item"><div class="grow"><strong>${formatDate(d.date)}</strong>
          <small>Marked by ${escapeHtml(d.teacherName)}</small></div>
          <span class="pill ${d.present ? 'low' : 'overdue'}">${d.present ? 'Present' : 'Absent'}</span>
        </div>`).join('')}</div>`;
  } else {
    $('myAttendanceBadge').textContent = '—';
    $('myAttendanceBox').innerHTML =
      '<p class="muted">Not linked yet. When your teacher adds you to the class list with your StudyFlow email, your attendance will appear here.</p>';
  }

  $('myAssignmentsBox').innerHTML = myAssignments.length ? myAssignments.map((a) => `
    <div class="mini-item wrap"><div class="grow">
      <strong>${escapeHtml(a.title)}</strong>
      <small>${escapeHtml(a.subject || '')}${a.className ? ` · ${escapeHtml(a.className)}` : ''}${a.dueDate ? ` · Due ${formatDate(a.dueDate)}` : ''} · by ${escapeHtml(a.teacherName)}</small>
    </div>
    ${a.evaluated
      ? `<span class="pill low">Evaluated${a.marksObtained != null ? ` · ${fmtNum(a.marksObtained)}/${fmtNum(a.maxMarks)}` : ''}</span>`
      : a.completed
        ? `<span class="pill today">Submitted${a.marksObtained != null ? ` · ${fmtNum(a.marksObtained)}/${fmtNum(a.maxMarks)}` : ''}</span>`
        : '<span class="pill medium">Pending</span>'}
    ${a.feedback ? `<div class="feedback-box"><strong>Teacher feedback:</strong> ${escapeHtml(a.feedback)}</div>` : ''}
    ${a.submissionText ? `<div class="feedback-box"><strong>Your answer:</strong> ${escapeHtml(a.submissionText)}</div>` : ''}
    ${a.fileName ? `<div class="muted"> ${escapeHtml(a.fileName)}</div>` : ''}
    <form class="submit-box" data-submit-assignment="${a.assignmentId}">
      <label>${a.completed ? 'Update your submission' : 'Your answer'}
        <textarea rows="2" maxlength="5000" placeholder="Write your answer here…" data-submit-text></textarea>
      </label>
      <label>Attach file (image/PDF, max 2 MB)
        <input type="file" accept="image/png,image/jpeg,image/webp,application/pdf" data-submit-file />
      </label>
      <div class="portal-form-actions">
        <button class="btn btn-primary" type="submit">${a.completed ? 'Resubmit' : 'Submit assignment'}</button>
      </div>
    </form>
    </div>`).join('')
    : '<p class="muted">No assignments yet. Join a class above, or they will appear here when your teacher creates them.</p>';
}

function resetMarkForm() {
  $('markId').value = '';
  $('markForm').reset();
  $('markTotal').value = 100;
  $('markCredits').value = 3;
  $('saveMarkBtn').textContent = 'Add marks';
  $('cancelMarkEdit').hidden = true;
  $('markError').textContent = '';
}

async function handleMarkSubmit(event) {
  event.preventDefault();
  const id = $('markId').value;
  const payload = {
    subjectName: $('markSubject').value.trim(),
    semester: Number($('markSemester').value),
    internalMarks: $('markInternal').value === '' ? null : Number($('markInternal').value),
    marksObtained: Number($('markObtained').value),
    totalMarks: Number($('markTotal').value),
    credits: Number($('markCredits').value)
  };
  try {
    if (id) {
      await api(`/api/student/marks/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Marks updated');
    } else {
      await api('/api/student/marks', { method: 'POST', body: JSON.stringify(payload) });
      toast('Marks added CGPA updated');
    }
    resetMarkForm();
    await loadStudentPortal();
  } catch (error) {
    $('markError').textContent = error.message;
  }
}

async function handleDocSubmit(event) {
  event.preventDefault();
  const file = $('docFile').files[0];
  if (!file) { $('docError').textContent = 'Please choose a file.'; return; }
  if (file.size > 2 * 1024 * 1024) {
    $('docError').textContent = 'File is too large. Please upload a file under 2 MB.';
    return;
  }
  const form = new FormData();
  form.append('name', $('docName').value.trim());
  form.append('file', file);
  $('uploadDocBtn').disabled = true;
  try {
    const response = await fetch('/api/student/documents', {
      method: 'POST',
      headers: state.token ? { Authorization: `Bearer ${state.token}` } : {},
      body: form
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.error || 'Upload failed. Please try again.');
    toast('Document saved');
    $('docForm').reset();
    $('docError').textContent = '';
    await loadStudentPortal();
  } catch (error) {
    $('docError').textContent = error.message;
  } finally {
    $('uploadDocBtn').disabled = false;
  }
}

async function viewDocument(id) {
  try {
    const response = await fetch(`/api/student/documents/${id}/download`, {
      headers: state.token ? { Authorization: `Bearer ${state.token}` } : {}
    });
    if (!response.ok) throw new Error('Could not open the document.');
    const blob = await response.blob();
    window.open(URL.createObjectURL(blob), '_blank');
  } catch (error) {
    toast(error.message);
  }
}

/* ---------- Teacher tab ---------- */

async function loadTeacherPortal() {
  const [overview, roster, summary, assignments, teacherMarks, teacherClasses,
         teacherAnnouncements, analytics] = await Promise.all([
    api('/api/teacher/overview'),
    api('/api/teacher/roster'),
    api('/api/teacher/attendance/summary'),
    api('/api/teacher/assignments'),
    api('/api/teacher/marks'),
    api('/api/teacher/classes'),
    api('/api/teacher/announcements'),
    api('/api/teacher/analytics')
  ]);
  Object.assign(state.portal, { overview, roster, attendanceSummary: summary, assignments,
    teacherMarks, teacherClasses, teacherAnnouncements, analytics });
  if (!state.portal.attendanceDate) {
    state.portal.attendanceDate = todayStr();
    $('attendanceDate').value = state.portal.attendanceDate;
    await loadAttendanceForDate();
  }
  renderTeacherPortal();
}

function renderTeacherPortal() {
  const { overview, roster, attendanceSummary, assignments, teacherMarks } = state.portal;
  if (!overview) return;
  $('teacherStats').innerHTML = [
    statCard('', String(overview.totalStudents), 'Class students'),
    statCard('', overview.totalStudents ? `${overview.averageAttendancePercent}%` : '—', 'Average attendance'),
    statCard('', `${overview.pendingAssignments} / ${overview.totalAssignments}`, 'Assignments pending'),
    statCard('', String(overview.lowAttendance.length), 'Students below 75%')
  ].join('');

  $('lowAttendanceBox').innerHTML = overview.lowAttendance.length
    ? overview.lowAttendance.map((s) => `
      <div class="mini-item"><div class="grow"><strong>${escapeHtml(s.studentName)}</strong>
        <small>${escapeHtml(s.rollNo || '')} · ${s.presentDays}/${s.totalDays} days</small></div>
        <span class="pill overdue">${s.percent}%</span></div>`).join('')
    : '<p class="muted">Good news — no student is below 75% attendance.</p>';

  $('toppersBox').innerHTML = overview.toppers.length
    ? overview.toppers.map((s, i) => `
      <div class="mini-item"><div class="grow"><strong>${i + 1}. ${escapeHtml(s.studentName)}</strong>
        <small>${s.subjects} subject(s)</small></div>
        <span class="pill low">${s.averagePercent}% avg</span></div>`).join('')
    : '<p class="muted">Enter student marks below and toppers will appear here.</p>';

  $('rosterTable').innerHTML = `
    <thead><tr><th>Name</th><th>Roll no</th><th>Class</th><th>Email</th><th></th></tr></thead>
    <tbody>${roster.length ? roster.map((r) => `
      <tr><td data-label="Name"><strong>${escapeHtml(r.name)}</strong></td>
        <td data-label="Roll no">${escapeHtml(r.rollNo || '—')}</td>
        <td data-label="Class">${escapeHtml(r.className || '—')}</td>
        <td data-label="Email">${escapeHtml(r.email || '—')}</td>
        <td><div class="row-actions">
          <button class="small-btn" type="button" data-edit-roster="${r.id}">Edit</button>
          <button class="small-btn danger" type="button" data-delete-roster="${r.id}">Delete</button>
        </div></td></tr>`).join('')
      : emptyRow(5, 'No students yet. Add your class students above.')}
    </tbody>`;

  $('teacherMarkStudent').innerHTML = roster.length
    ? roster.map((r) => `<option value="${r.id}">${escapeHtml(r.name)}${r.rollNo ? ` (${escapeHtml(r.rollNo)})` : ''}</option>`).join('')
    : '<option value="">Add a student first</option>';

  renderAttendanceList();

  $('attendanceSummaryTable').innerHTML = `
    <thead><tr><th>Student</th><th>Roll no</th><th>Present</th><th>Total days</th><th>%</th></tr></thead>
    <tbody>${attendanceSummary.length ? attendanceSummary.map((s) => `
      <tr><td data-label="Student"><strong>${escapeHtml(s.studentName)}</strong></td>
        <td data-label="Roll no">${escapeHtml(s.rollNo || '—')}</td>
        <td data-label="Present">${s.presentDays}</td><td data-label="Total">${s.totalDays}</td>
        <td data-label="%"><span class="pill ${s.totalDays && s.percent < 75 ? 'overdue' : 'low'}">${s.totalDays ? `${s.percent}%` : '—'}</span></td></tr>`).join('')
      : emptyRow(5, 'No students yet.')}
    </tbody>`;

  $('assignmentList').innerHTML = assignments.length ? assignments.map((a) => `
    <div class="mini-item"><div class="grow">
      <strong>${escapeHtml(a.title)}</strong>
      <small>${escapeHtml(a.subject || '')}${a.dueDate ? ` · Due ${formatDate(a.dueDate)}` : ''} · Max ${fmtNum(a.maxMarks)} marks · ${a.completedCount}/${a.totalStudents} completed</small>
    </div>
    <button class="small-btn" type="button" data-open-submissions="${a.id}">Submissions</button>
    <button class="small-btn" type="button" data-edit-assignment="${a.id}">Edit</button>
    <button class="small-btn danger" type="button" data-delete-assignment="${a.id}">Delete</button>
    </div>`).join('')
    : '<p class="muted">No assignments yet. Create the first assignment above.</p>';

  $('teacherMarksTable').innerHTML = `
    <thead><tr><th>Student</th><th>Subject</th><th>Sem</th><th>Internal</th><th>Marks</th><th>%</th><th>Status</th><th></th></tr></thead>
    <tbody>${teacherMarks.length ? teacherMarks.map((m) => `
      <tr><td><strong>${escapeHtml(m.rosterStudentName || '')}</strong></td>
        <td>${escapeHtml(m.subjectName)}</td>
        <td>${m.semester}</td>
        <td>${m.internalMarks == null ? '—' : fmtNum(m.internalMarks)}</td>
        <td>${fmtNum(m.marksObtained)} / ${fmtNum(m.totalMarks)}</td>
        <td>${m.percentage}%</td>
        <td data-label="Status"><span class="pill ${m.published ? 'low' : 'medium'}">${m.published ? 'Published' : 'Hidden'}</span></td>
        <td><div class="row-actions">
          <button class="small-btn" type="button" data-publish-mark="${m.id}:${m.published ? 'false' : 'true'}">${m.published ? 'Unpublish' : 'Publish'}</button>
          <button class="small-btn" type="button" data-edit-teacher-mark="${m.id}">Edit</button>
          <button class="small-btn danger" type="button" data-delete-teacher-mark="${m.id}">Delete</button>
        </div></td></tr>`).join('')
      : emptyRow(8, 'No marks entered yet.')}
    </tbody>`;
  renderTeacherExtras();
}

function renderTeacherExtras() {
  const verified = !state.student || state.student.verified !== false;
  $('teacherVerifiedBadge').innerHTML = verified
    ? '<span class="badge verified-badge"> Verified teacher</span>'
    : '<span class="pill medium verified-badge">⏳ Pending verification — an admin will approve your teacher account. You can use all teacher features meanwhile.</span>';
  const classOptions = (selected) => '<option value="">No class</option>' +
    state.portal.teacherClasses.map((c) =>
      `<option value="${c.id}" ${String(selected) === String(c.id) ? 'selected' : ''}>${escapeHtml(c.name)}</option>`).join('');
  $('announcementClass').innerHTML = state.portal.teacherClasses.length
    ? state.portal.teacherClasses.map((c) => `<option value="${c.id}">${escapeHtml(c.name)}</option>`).join('')
    : '<option value="">Create a class first</option>';
  $('rosterClassSelect').innerHTML = classOptions($('rosterClassSelect').value);
  $('assignmentClass').innerHTML = '<option value="">Whole class list</option>' +
    state.portal.teacherClasses.map((c) => `<option value="${c.id}">${escapeHtml(c.name)}</option>`).join('');

  $('teacherClassesBox').innerHTML = state.portal.teacherClasses.length
    ? state.portal.teacherClasses.map((c) => `
      <div class="mini-item wrap"><div class="grow">
        <strong>${escapeHtml(c.name)}</strong>
        <small>${escapeHtml(c.subject || '')} · ${c.memberCount} student(s) joined</small></div>
        <span class="join-code" title="Joining code">${escapeHtml(c.joinCode)}</span>
        <button class="small-btn" type="button" data-class-members="${c.id}">Members</button>
        <button class="small-btn danger" type="button" data-delete-class="${c.id}">Delete</button>
      </div>`).join('')
    : '<p class="muted">No classes yet. Create your first class above.</p>';

  $('teacherAnnouncementsBox').innerHTML = state.portal.teacherAnnouncements.length
    ? state.portal.teacherAnnouncements.slice(0, 5).map((a) => `
      <div class="mini-item"><div class="grow"><strong>${escapeHtml(a.title)}</strong>
        <small>${escapeHtml(a.className || '')} · ${escapeHtml(a.message)}</small></div></div>`).join('')
    : '<p class="muted">No announcements yet.</p>';

  const an = state.portal.analytics;
  if (!an) { $('analyticsBox').innerHTML = '<p class="muted">Analytics will appear here.</p>'; return; }
  const bar = (label, percent, right) => `
    <div class="bar-row"><span>${escapeHtml(label)}</span>
      <div class="bar-track"><div class="bar-fill" style="width:${Math.min(100, Math.max(0, percent))}%"></div></div>
      <span class="row-meta">${escapeHtml(right)}</span></div>`;
  const maxDist = Math.max(1, ...an.gradeDistribution.map((g) => g.count));
  $('analyticsBox').innerHTML = `
    <h3>Average % by subject</h3>
    ${an.subjectAverages.length ? an.subjectAverages.map((s) =>
      bar(s.subject, s.averagePercent, `${s.averagePercent}% (${s.count})`)).join('')
      : '<p class="muted">Enter student marks to see subject performance.</p>'}
    <h3 style="margin-top:1rem">Grade distribution</h3>
    ${an.gradeDistribution.map((g) => bar(g.label, g.count * 100 / maxDist, String(g.count))).join('')}
    <h3 style="margin-top:1rem">Assignment completion</h3>
    ${an.assignmentCompletion.length ? an.assignmentCompletion.map((a) =>
      bar(a.title, a.percent, `${a.completed}/${a.total}`)).join('')
      : '<p class="muted">No assignments yet.</p>'}
    <h3 style="margin-top:1rem">Attendance trend by month</h3>
    ${an.attendanceTrend.length ? an.attendanceTrend.map((m) =>
      bar(m.month, m.percent, `${m.percent}%`)).join('')
      : '<p class="muted">Take attendance to see the trend.</p>'}`;
}

function renderAttendanceList() {
  const { roster, attendanceEntries } = state.portal;
  $('attendanceList').innerHTML = roster.length ? roster.map((r) => {
    const present = attendanceEntries[r.id] !== false; // default present
    return `
    <div class="attendance-row">
      <div class="grow"><strong>${escapeHtml(r.name)}</strong>
        <small>${escapeHtml(r.rollNo || '')}${r.className ? ` · ${escapeHtml(r.className)}` : ''}</small></div>
      <div class="present-toggle">
        <button type="button" data-attendance="${r.id}:true" class="${present ? 'on-present' : ''}">Present</button>
        <button type="button" data-attendance="${r.id}:false" class="${present ? '' : 'on-absent'}">Absent</button>
      </div>
    </div>`;
  }).join('') : '<p class="muted">Add class students first, then take attendance.</p>';
}

async function loadAttendanceForDate() {
  const date = $('attendanceDate').value || todayStr();
  state.portal.attendanceDate = date;
  const data = await api(`/api/teacher/attendance?date=${date}`);
  state.portal.attendanceEntries = {};
  data.entries.forEach((e) => { state.portal.attendanceEntries[e.rosterStudentId] = e.present; });
  renderAttendanceList();
}

async function handleAttendanceSubmit(event) {
  event.preventDefault();
  const date = $('attendanceDate').value;
  if (!date) { $('attendanceError').textContent = 'Please choose a date.'; return; }
  const entries = state.portal.roster.map((r) => ({
    rosterStudentId: r.id,
    present: state.portal.attendanceEntries[r.id] !== false
  }));
  if (!entries.length) { $('attendanceError').textContent = 'Add class students first.'; return; }
  try {
    await api('/api/teacher/attendance', {
      method: 'POST', body: JSON.stringify({ date, entries })
    });
    $('attendanceError').textContent = '';
    toast(`Attendance saved for ${formatDate(date)}`);
    await loadTeacherPortal();
  } catch (error) {
    $('attendanceError').textContent = error.message;
  }
}

function resetRosterForm() {
  $('rosterId').value = '';
  $('rosterForm').reset();
  $('saveRosterBtn').textContent = 'Add student';
  $('cancelRosterEdit').hidden = true;
  $('rosterError').textContent = '';
}

async function handleRosterSubmit(event) {
  event.preventDefault();
  const id = $('rosterId').value;
  const payload = {
    name: $('rosterName').value.trim(),
    rollNo: $('rosterRoll').value.trim() || null,
    className: $('rosterClass').value.trim() || null,
    email: $('rosterEmail').value.trim() || null,
    classId: Number($('rosterClassSelect').value) || null
  };
  try {
    if (id) {
      await api(`/api/teacher/roster/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Student updated');
    } else {
      await api('/api/teacher/roster', { method: 'POST', body: JSON.stringify(payload) });
      toast('Student added to class');
    }
    resetRosterForm();
    await loadTeacherPortal();
  } catch (error) {
    $('rosterError').textContent = error.message;
  }
}

function resetAssignmentForm() {
  $('assignmentId').value = '';
  $('assignmentForm').reset();
  $('assignmentMax').value = 10;
  $('saveAssignmentBtn').textContent = 'Add assignment';
  $('cancelAssignmentEdit').hidden = true;
  $('assignmentError').textContent = '';
}

async function handleAssignmentSubmit(event) {
  event.preventDefault();
  const id = $('assignmentId').value;
  const payload = {
    title: $('assignmentTitle').value.trim(),
    subject: $('assignmentSubject').value.trim() || null,
    dueDate: $('assignmentDue').value || null,
    maxMarks: Number($('assignmentMax').value),
    classId: Number($('assignmentClass').value) || null
  };
  try {
    if (id) {
      await api(`/api/teacher/assignments/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Assignment updated');
    } else {
      await api('/api/teacher/assignments', { method: 'POST', body: JSON.stringify(payload) });
      toast('Assignment created');
    }
    resetAssignmentForm();
    await loadTeacherPortal();
  } catch (error) {
    $('assignmentError').textContent = error.message;
  }
}

async function openSubmissions(assignmentId) {
  const assignment = state.portal.assignments.find((a) => a.id === assignmentId);
  const submissions = await api(`/api/teacher/assignments/${assignmentId}/submissions`);
  state.portal.openAssignmentId = assignmentId;
  $('submissionTitle').textContent =
    `Submissions — ${assignment ? assignment.title : ''} (max ${assignment ? fmtNum(assignment.maxMarks) : ''} marks)`;
  $('submissionList').innerHTML = submissions.length ? submissions.map((s) => `
    <div class="submission-row" data-submission-row="${s.rosterStudentId}">
      <div class="grow"><strong>${escapeHtml(s.studentName)}</strong>
        <small>${escapeHtml(s.rollNo || '')}</small></div>
      <label class="check-label">
        <input type="checkbox" data-sub-completed ${s.completed ? 'checked' : ''} /> Completed
      </label>
      <input type="number" min="0" step="0.5" placeholder="Marks" data-sub-marks
        value="${s.marksObtained == null ? '' : s.marksObtained}" aria-label="Marks obtained" />
      ${s.submissionText ? `<div class="feedback-box"><strong>Student answer:</strong> ${escapeHtml(s.submissionText)}</div>` : ''}
      ${s.fileName ? `<button class="small-btn" type="button" data-sub-file="${s.rosterStudentId}"> ${escapeHtml(s.fileName)}</button>` : ''}
      <label style="flex:1;min-width:200px">Feedback
        <input type="text" maxlength="2000" placeholder="Feedback for the student" data-sub-feedback
          value="${escapeHtml(s.feedback || '')}" />
      </label>
    </div>`).join('')
    : '<p class="muted">Add class students first.</p>';
  $('submissionError').textContent = '';
  $('submissionBox').hidden = false;
  $('submissionBox').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
}

async function handleSubmissionSubmit(event) {
  event.preventDefault();
  const assignmentId = state.portal.openAssignmentId;
  if (!assignmentId) return;
  const entries = [...document.querySelectorAll('[data-submission-row]')].map((row) => ({
    rosterStudentId: Number(row.dataset.submissionRow),
    completed: row.querySelector('[data-sub-completed]').checked,
    marksObtained: row.querySelector('[data-sub-marks]').value === ''
      ? null : Number(row.querySelector('[data-sub-marks]').value),
    feedback: row.querySelector('[data-sub-feedback]').value.trim() || null
  }));
  try {
    await api(`/api/teacher/assignments/${assignmentId}/submissions`, {
      method: 'PUT', body: JSON.stringify({ entries })
    });
    toast('Submissions saved');
    await loadTeacherPortal();
    await openSubmissions(assignmentId);
  } catch (error) {
    $('submissionError').textContent = error.message;
  }
}

function resetTeacherMarkForm() {
  $('teacherMarkId').value = '';
  $('teacherMarkForm').reset();
  $('teacherMarkTotal').value = 100;
  $('teacherMarkCredits').value = 3;
  $('saveTeacherMarkBtn').textContent = 'Add marks';
  $('cancelTeacherMarkEdit').hidden = true;
  $('teacherMarkError').textContent = '';
}

async function handleTeacherMarkSubmit(event) {
  event.preventDefault();
  const id = $('teacherMarkId').value;
  const payload = {
    rosterStudentId: Number($('teacherMarkStudent').value) || null,
    subjectName: $('teacherMarkSubject').value.trim(),
    semester: Number($('teacherMarkSemester').value),
    internalMarks: $('teacherMarkInternal').value === '' ? null : Number($('teacherMarkInternal').value),
    marksObtained: Number($('teacherMarkObtained').value),
    totalMarks: Number($('teacherMarkTotal').value),
    credits: Number($('teacherMarkCredits').value)
  };
  try {
    if (id) {
      await api(`/api/teacher/marks/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
      toast('Marks updated');
    } else {
      await api('/api/teacher/marks', { method: 'POST', body: JSON.stringify(payload) });
      toast('Marks added');
    }
    resetTeacherMarkForm();
    await loadTeacherPortal();
  } catch (error) {
    $('teacherMarkError').textContent = error.message;
  }
}


/* ---------- Portal v2: classes, grading, notifications, admin ---------- */

function renderMyClasses() {
  $('myClassesBox').innerHTML = state.portal.myClasses.length
    ? state.portal.myClasses.map((c) => `
      <div class="mini-item"><div class="grow"><strong>${escapeHtml(c.name)}</strong>
        <small>${escapeHtml(c.subject || '')} · Teacher: ${escapeHtml(c.teacherName)} · ${c.memberCount} student(s)</small></div>
        <span class="join-code">${escapeHtml(c.joinCode)}</span></div>`).join('')
    : '<p class="muted">You have not joined any class yet. Ask your teacher for the joining code.</p>';
  $('announcementsBox').innerHTML = state.portal.announcements.length
    ? state.portal.announcements.map((a) => `
      <div class="mini-item"><div class="grow"><strong>${escapeHtml(a.title)}</strong>
        <small>${escapeHtml(a.className || '')} · ${escapeHtml(a.teacherName)}</small>
        <div>${escapeHtml(a.message)}</div></div></div>`).join('')
    : '<p class="muted">No announcements yet.</p>';
}

function renderGradingBands() {
  $('gradingBandsBox').innerHTML = state.portal.gradingBands.map((b, i) => `
    <div class="band-row" data-band-row="${i}">
      <label>Minimum %
        <input type="number" min="0" max="100" step="1" value="${b.minPercent}" data-band-min />
      </label>
      <label>Grade points
        <input type="number" min="0" max="10" step="1" value="${b.points}" data-band-points />
      </label>
      <button class="small-btn danger" type="button" data-remove-band="${i}">Remove</button>
    </div>`).join('');
}

async function loadNotifications() {
  if (!state.token) return;
  state.portal.notifications = await api('/api/notifications');
  renderNotifications();
  renderChrome(todayStr());
}

function renderNotifications() {
  const { items } = state.portal.notifications;
  $('notificationList').innerHTML = items.length ? items.map((n) => `
    <div class="mini-item notification-item ${n.read ? '' : 'unread'}">
      <div class="grow"><strong>${escapeHtml(n.title)}</strong>
        <small>${escapeHtml(n.type)} · ${timeAgo(n.createdAt)}</small>
        <div>${escapeHtml(n.message)}</div></div>
      ${n.read ? '' : `<button class="small-btn" type="button" data-read-notification="${n.id}">Mark read</button>`}
    </div>`).join('')
    : '<p class="muted">No notifications yet. Assignment, marks, attendance and announcement updates will appear here.</p>';
}

/* Admin metadata correction: load by ID, edit fields, save; delete needs double confirm. */
let adminFixPaper = null;
async function adminFixLoad() {
  const id = $('adminFixId').value.trim();
  if (!id) { toast('Type the paper ID first.'); return; }
  const paper = await api(`/api/question-bank/admin/papers/${id}/metadata`);
  adminFixPaper = paper;
  $('adminFixTitle').value = paper.title || '';
  $('adminFixSubject').value = paper.subject || '';
  $('adminFixSubjectCode').value = paper.subjectCode || '';
  $('adminFixBoard').value = paper.board || '';
  $('adminFixLevel').value = paper.academicLevel || 'SCHOOL';
  $('adminFixClass').value = paper.classLevel ?? '';
  $('adminFixDepartment').value = paper.department || '';
  $('adminFixSemester').value = paper.semester ?? '';
  $('adminFixYear').value = paper.year ?? '';
  $('adminFixRegulation').value = paper.regulation || '';
  $('adminFixInstitution').value = paper.institution || '';
  $('adminFixExamType').value = paper.examType || '';
  $('adminFixSourceUrl').value = paper.sourceUrl || '';
  $('adminFixMeta').textContent = `Paper ${paper.id} · ${paper.fileName} · ${Math.round((paper.sizeBytes || 0) / 1024)} KB · status ${paper.status}. Saving changes details only, not the PDF.`;
  $('adminFixForm').hidden = false;
  toast('Paper loaded. Correct the details, then tap Save corrections.');
}
async function adminFixSave() {
  if (!adminFixPaper) { toast('Load a paper first.'); return; }
  const num = (id) => { const v = $(id).value.trim(); return v === '' ? null : Number(v); };
  const payload = {
    title: $('adminFixTitle').value.trim(), subject: $('adminFixSubject').value.trim(),
    subjectCode: $('adminFixSubjectCode').value.trim() || null,
    board: $('adminFixBoard').value.trim() || null, academicLevel: $('adminFixLevel').value,
    classLevel: num('adminFixClass'), department: $('adminFixDepartment').value.trim() || null,
    semester: num('adminFixSemester'), year: num('adminFixYear'),
    regulation: $('adminFixRegulation').value.trim() || null,
    institution: $('adminFixInstitution').value.trim() || null,
    examType: $('adminFixExamType').value.trim() || null,
    sourceUrl: $('adminFixSourceUrl').value.trim() || null
  };
  if (!payload.title || !payload.subject) { toast('Title and subject are required.'); return; }
  adminFixPaper = await api(`/api/question-bank/admin/papers/${adminFixPaper.id}/metadata`,
    { method: 'PUT', body: JSON.stringify(payload) });
  toast('Paper details corrected and saved.');
  await loadAdmin().catch(() => {});
}
async function adminFixDelete() {
  if (!adminFixPaper) { toast('Load a paper first.'); return; }
  const warning = `Delete paper ${adminFixPaper.id} "${adminFixPaper.title}" permanently? `
    + 'The PDF and its details will be removed for all students. This cannot be undone.';
  if (!window.confirm(warning)) return;
  if (!window.confirm('Are you fully sure? Tap OK only if this paper must be deleted.')) return;
  await api(`/api/question-bank/papers/${adminFixPaper.id}`, { method: 'DELETE' });
  adminFixPaper = null;
  $('adminFixForm').hidden = true;
  toast('Paper deleted.');
  await loadAdmin().catch(() => {});
}

async function loadAdmin() {
  state.portal.adminTeachers = await api('/api/admin/teachers');
  $('adminTeachersBox').innerHTML = state.portal.adminTeachers.length
    ? state.portal.adminTeachers.map((teacher) => `
      <div class="mini-item wrap"><div class="grow"><strong>${escapeHtml(teacher.name)}</strong>
        <small>${escapeHtml(teacher.email)}</small></div>
        <span class="pill ${teacher.verified ? 'low' : 'medium'}">${teacher.verified ? 'Verified' : 'Pending'}</span>
        <button class="small-btn" type="button" data-verify-teacher="${teacher.id}:${teacher.verified ? 'false' : 'true'}">
          ${teacher.verified ? 'Unverify' : 'Approve'}</button>
      </div>`).join('')
    : '<p class="muted">No teacher accounts yet.</p>';
  try {
    const c = await api('/api/admin/completeness');
    const fmt = (o) => Object.entries(o || {}).map(([k, v]) => `${k}: ${v}`).join(' · ');
    $('completenessBox').innerHTML = `<div class="mini-item wrap"><div class="grow"><strong>Total approved papers: ${c.totalApproved}</strong>`
      + `<div class="muted">Board — ${escapeHtml(fmt(c.byBoard))}</div>`
      + `<div class="muted">Department — ${escapeHtml(fmt(c.byDepartment))}</div>`
      + `<div class="muted">Semester — ${escapeHtml(fmt(c.bySemester))}</div>`
      + `<div class="muted">Class — ${escapeHtml(fmt(c.byClass))}</div>`
      + `<div class="muted">Year — ${escapeHtml(fmt(c.byYear))}</div>`
      + `<div class="muted">Regulation — ${escapeHtml(fmt(c.byRegulation))}</div>`
      + `<div class="muted">Missing source URL: ${c.missingSourceUrl} · Missing subject code: ${c.missingSubjectCode} · Duplicate-title groups: ${c.duplicateTitleGroups ?? '-'} · Unclassified college: ${c.unclassified ?? '-'} · Checked: ${(c.lastVerificationAt || '').slice(0, 10)}</div>`
      + (c.backupStatus ? `<div class="muted">Backup: ${c.backupStatus.historyCount} record(s)`
        + (c.backupStatus.latestAt ? ` · latest ${escapeHtml(c.backupStatus.latestType || '')} ${escapeHtml(c.backupStatus.latestAt.slice(0, 10))}` : ' · no backup recorded yet')
        + (c.backupStatus.lastManualExportAt ? ` · last download ${escapeHtml(c.backupStatus.lastManualExportAt.slice(0, 10))}` : ' · no manual download yet')
        + `</div><div class="muted">${escapeHtml(c.backupStatus.note || '')}</div>` : '')
      + (c.knownLimits || []).map((x) => `<div class="muted">• ${escapeHtml(x)}</div>`).join('')
      + `</div></div>`;
  } catch (e) { $('completenessBox').innerHTML = '<p class="muted">Completeness unavailable.</p>'; }
  await loadCollector().catch(() => {});
}


/* ---------- Automatic Paper Collector (admin) ---------- */
let collectorPage = 0;
async function loadCollector() {
  const dash = await api('/api/admin/collector/dashboard');
  const counts = Object.entries(dash.byStatus || {}).map(([k, v]) => `${k}: ${v}`).join(' · ');
  const boards = Object.entries(dash.byBoard || {}).map(([k, v]) => `${k}: ${v}`).join(' · ');
  $('collectorDashboard').innerHTML = `<div class="mini-item wrap"><div class="grow">
    <strong>Total staged: ${dash.total}</strong><small>${escapeHtml(counts)}</small>
    <div class="muted">${escapeHtml(boards)}</div></div></div>`;
  const params = new URLSearchParams({ page: collectorPage, size: 10 });
  if ($('collectorBoardFilter').value) params.set('board', $('collectorBoardFilter').value);
  if ($('collectorStatusFilter').value) params.set('status', $('collectorStatusFilter').value);
  if ($('collectorSearch').value.trim()) params.set('q', $('collectorSearch').value.trim());
  const data = await api(`/api/admin/collector/staged?${params}`);
  $('collectorPageInfo').textContent = `Page ${data.page + 1} of ${Math.max(data.totalPages, 1)} · ${data.total} papers`;
  $('collectorList').innerHTML = data.papers.length ? data.papers.map((s) => `
    <div class="mini-item wrap"><div class="grow">
      <strong>${escapeHtml(s.title)}</strong>
      <small>${escapeHtml(s.board)} · Class ${s.classLevel || '—'} · ${escapeHtml(s.subject || '')} ${escapeHtml(s.subjectCode || '')} · ${s.year || ''} · ${escapeHtml(s.documentCategory)}</small>
      <div class="muted">${escapeHtml(s.verificationNotes || s.errorMessage || '')}</div>
      <div class="muted">Source: ${s.sourceUrl ? `<a href="${escapeHtml(s.sourceUrl)}" target="_blank" rel="noopener">${escapeHtml(s.sourceDomain || s.sourceUrl)}</a>` : '—'}
      · Size: ${s.sizeBytes ? Math.round(s.sizeBytes / 1024) + ' KB' : 'not downloaded'}
      · SHA-256: ${escapeHtml((s.fileHash || '—').slice(0, 16))}…
      · Confidence: ${s.confidence == null ? '—' : s.confidence + '%'}
      · OCR/extraction: ${escapeHtml(s.extractionStatus || '—')}
      ${s.duplicateOf ? '· Duplicate of: ' + escapeHtml(s.duplicateOf) : ''}</div>
      ${s.extractedPreview ? `<div class="muted">${escapeHtml(s.extractedPreview.slice(0, 240))}…</div>` : ''}
    </div>
    <span class="pill">${escapeHtml(s.status)}</span>
    <button class="small-btn" type="button" data-collector="download:${s.id}">Download & verify</button>
    <button class="small-btn" type="button" data-collector="approve:${s.id}">Approve & import</button>
    <button class="small-btn" type="button" data-collector="review:${s.id}">Manual review</button>
    <button class="small-btn" type="button" data-collector="reject:${s.id}">Reject</button>
    </div>`).join('')
    : '<p class="muted">No staged papers yet. Tap Discover official papers.</p>';
}

function currentMonthValue() {
  const d = new Date();
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`;
}

async function loadMonthlyReport() {
  const month = $('monthlyMonth').value || currentMonthValue();
  const rows = await api(`/api/teacher/attendance/monthly?month=${month}`);
  $('monthlyTable').innerHTML = `
    <thead><tr><th>Student</th><th>Roll no</th><th>Present</th><th>Total</th><th>%</th><th>Warning</th></tr></thead>
    <tbody>${rows.length ? rows.map((r) => `
      <tr><td data-label="Student"><strong>${escapeHtml(r.studentName)}</strong></td>
        <td data-label="Roll no">${escapeHtml(r.rollNo || '—')}</td>
        <td data-label="Present">${r.presentDays}</td>
        <td data-label="Total">${r.totalDays}</td>
        <td data-label="%">${r.totalDays ? `${r.percent}%` : '—'}</td>
        <td data-label="Warning">${r.lowAttendanceWarning
          ? '<span class="pill overdue"> Below 75%</span>' : '<span class="pill low">OK</span>'}</td></tr>`).join('')
      : emptyRow(6, 'No students yet.')}
    </tbody>`;
}

async function loadMyMonthly() {
  const month = $('myMonthlyMonth').value || currentMonthValue();
  const data = await api(`/api/student/attendance/monthly?month=${month}`);
  $('myMonthlyBox').innerHTML = !data.linked
    ? '<p class="muted">Join a class or ask your teacher to add your email to see monthly attendance.</p>'
    : `<p><strong>${escapeHtml(data.month)}</strong>: ${data.presentDays}/${data.totalDays} days
        (${data.percent}%) ${data.lowAttendanceWarning
          ? '<span class="pill overdue"> Below 75% — be careful!</span>' : ''}</p>
       <div class="mini-list">${data.days.map((d) => `
        <div class="mini-item"><div class="grow"><strong>${formatDate(d.date)}</strong>
          <small>Marked by ${escapeHtml(d.teacherName)}</small></div>
          <span class="pill ${d.present ? 'low' : 'overdue'}">${d.present ? 'Present' : 'Absent'}</span>
        </div>`).join('') || '<p class="muted">No attendance marked this month.</p>'}</div>`;
}

function collectBands() {
  return [...document.querySelectorAll('[data-band-row]')].map((row) => ({
    minPercent: Number(row.querySelector('[data-band-min]').value),
    points: Number(row.querySelector('[data-band-points]').value)
  }));
}

async function publishAll(published) {
  try {
    await api('/api/teacher/marks/publish-all', {
      method: 'PUT', body: JSON.stringify({ published })
    });
    toast(published ? 'All marks published Students notified' : 'All marks hidden from students');
    await loadTeacherPortal();
  } catch (e) { toast(e.message); }
}

function bindPortalEvents() {
  $('monthlyMonth').value = currentMonthValue();
  $('myMonthlyMonth').value = currentMonthValue();

  document.querySelectorAll('[data-bottom-view]').forEach((btn) =>
    btn.addEventListener('click', () => switchView(btn.dataset.bottomView)));
  $('bottomMoreBtn').addEventListener('click', () => { $('moreBackdrop').hidden = false; });
  $('moreCloseBtn').addEventListener('click', () => { $('moreBackdrop').hidden = true; });
  $('moreBackdrop').addEventListener('click', (e) => {
    if (e.target === $('moreBackdrop')) $('moreBackdrop').hidden = true;
  });
  document.querySelectorAll('[data-more-view]').forEach((btn) =>
    btn.addEventListener('click', () => {
      $('moreBackdrop').hidden = true;
      switchView(btn.dataset.moreView);
    }));
  $('moreSubjectsBtn').addEventListener('click', () => {
    $('moreBackdrop').hidden = true; openSubjectsModal();
  });
  $('moreThemeBtn').addEventListener('click', () => $('themeBtn').click());
  $('moreExportBtn').addEventListener('click', () => {
    $('moreBackdrop').hidden = true; exportTasks();
  });
  $('moreLogoutBtn').addEventListener('click', () => {
    $('moreBackdrop').hidden = true; logout();
  });

  $('bellBtn').addEventListener('click', async () => {
    $('notificationsCard').hidden = !$('notificationsCard').hidden;
    if (!$('notificationsCard').hidden) {
      try { await loadNotifications(); } catch (e) { toast(e.message); }
    }
  });
  $('closeNotificationsBtn').addEventListener('click', () => {
    $('notificationsCard').hidden = true;
  });
  $('markAllReadBtn').addEventListener('click', async () => {
    try {
      state.portal.notifications = await api('/api/notifications/read-all', { method: 'PUT' });
      renderNotifications(); renderChrome(todayStr());
    } catch (e) { toast(e.message); }
  });

  $('joinClassForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    try {
      const joined = await api('/api/student/classes/join', {
        method: 'POST',
        body: JSON.stringify({ code: $('joinClassCode').value.trim().toUpperCase() })
      });
      toast(`Joined ${joined.name}`);
      $('joinClassForm').reset();
      $('joinClassError').textContent = '';
      await loadStudentPortal();
      await loadNotifications().catch(() => {});
    } catch (e) { $('joinClassError').textContent = e.message; }
  });

  $('classForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    try {
      const created = await api('/api/teacher/classes', {
        method: 'POST',
        body: JSON.stringify({
          name: $('className').value.trim(),
          subject: $('classSubject').value.trim() || null
        })
      });
      toast(`Class created Joining code: ${created.joinCode}`);
      $('classForm').reset();
      $('classError').textContent = '';
      await loadTeacherPortal();
    } catch (e) { $('classError').textContent = e.message; }
  });

  $('announcementForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    const classId = $('announcementClass').value;
    if (!classId) { $('announcementError').textContent = 'Create a class first.'; return; }
    try {
      await api(`/api/teacher/classes/${classId}/announcements`, {
        method: 'POST',
        body: JSON.stringify({
          title: $('announcementTitle').value.trim(),
          message: $('announcementMessage').value.trim()
        })
      });
      toast('Announcement posted Students notified');
      $('announcementForm').reset();
      $('announcementError').textContent = '';
      await loadTeacherPortal();
    } catch (e) { $('announcementError').textContent = e.message; }
  });

  $('addBandBtn').addEventListener('click', () => {
    state.portal.gradingBands = collectBands();
    state.portal.gradingBands.push({ minPercent: 0, points: 0 });
    renderGradingBands();
  });
  $('saveGradingBtn').addEventListener('click', async () => {
    try {
      const saved = await api('/api/student/grading-config', {
        method: 'PUT', body: JSON.stringify({ bands: collectBands() })
      });
      state.portal.gradingBands = saved.bands;
      $('gradingError').textContent = '';
      toast('Grading rules saved CGPA updated');
      await loadStudentPortal();
    } catch (e) { $('gradingError').textContent = e.message; }
  });

  $('monthlyReportBtn').addEventListener('click', () =>
    loadMonthlyReport().catch((e) => toast(e.message)));
  $('myMonthlyBtn').addEventListener('click', () =>
    loadMyMonthly().catch((e) => toast(e.message)));
  $('publishAllBtn').addEventListener('click', () => publishAll(true));
  $('unpublishAllBtn').addEventListener('click', () => publishAll(false));

  document.addEventListener('submit', async (event) => {
    const form = event.target.closest('[data-submit-assignment]');
    if (!form) return;
    event.preventDefault();
    const assignmentId = form.dataset.submitAssignment;
    const text = form.querySelector('[data-submit-text]').value.trim();
    const file = form.querySelector('[data-submit-file]').files[0];
    if (!text && !file) { toast('Please write your answer or attach a file.'); return; }
    if (file && file.size > 2 * 1024 * 1024) {
      toast('File is too large. Please upload a file under 2 MB.'); return;
    }
    const data = new FormData();
    if (text) data.append('text', text);
    if (file) data.append('file', file);
    try {
      const response = await fetch(`/api/student/assignments/${assignmentId}/submit`, {
        method: 'POST',
        headers: state.token ? { Authorization: `Bearer ${state.token}` } : {},
        body: data
      });
      const body = await response.json().catch(() => ({}));
      if (!response.ok) throw new Error(body.error || 'Submission failed. Please try again.');
      toast('Assignment submitted');
      await loadStudentPortal();
    } catch (e) { toast(e.message); }
  });

  $('markForm').addEventListener('submit', handleMarkSubmit);
  $('cancelMarkEdit').addEventListener('click', resetMarkForm);
  $('docForm').addEventListener('submit', handleDocSubmit);
  $('rosterForm').addEventListener('submit', handleRosterSubmit);
  $('cancelRosterEdit').addEventListener('click', resetRosterForm);
  $('attendanceForm').addEventListener('submit', handleAttendanceSubmit);
  $('loadAttendanceBtn').addEventListener('click', () =>
    loadAttendanceForDate().catch((e) => { $('attendanceError').textContent = e.message; }));
  $('attendanceDate').addEventListener('change', () =>
    loadAttendanceForDate().catch((e) => { $('attendanceError').textContent = e.message; }));
  $('assignmentForm').addEventListener('submit', handleAssignmentSubmit);
  $('cancelAssignmentEdit').addEventListener('click', resetAssignmentForm);
  $('submissionForm').addEventListener('submit', handleSubmissionSubmit);
  $('teacherMarkForm').addEventListener('submit', handleTeacherMarkSubmit);
  $('cancelTeacherMarkEdit').addEventListener('click', resetTeacherMarkForm);

  document.addEventListener('click', async (event) => {
    const readNotif = event.target.closest('[data-read-notification]');
    if (readNotif) {
      try {
        state.portal.notifications = await api(
          `/api/notifications/${readNotif.dataset.readNotification}/read`, { method: 'PUT' });
        renderNotifications(); renderChrome(todayStr());
      } catch (e) { toast(e.message); }
      return;
    }
    const removeBand = event.target.closest('[data-remove-band]');
    if (removeBand) {
      state.portal.gradingBands = collectBands();
      state.portal.gradingBands.splice(Number(removeBand.dataset.removeBand), 1);
      renderGradingBands();
      return;
    }
    const membersBtn = event.target.closest('[data-class-members]');
    if (membersBtn) {
      try {
        const members = await api(`/api/teacher/classes/${membersBtn.dataset.classMembers}/members`);
        $('classMembersBox').innerHTML = members.length ? members.map((m) => `
          <div class="mini-item"><div class="grow"><strong>${escapeHtml(m.name)}</strong>
            <small>${escapeHtml(m.email)}</small></div></div>`).join('')
          : '<p class="muted">No students have joined this class yet. Share the joining code.</p>';
      } catch (e) { toast(e.message); }
      return;
    }
    const deleteClassBtn = event.target.closest('[data-delete-class]');
    if (deleteClassBtn) {
      askConfirm('Delete this class?',
        'Students will be removed from the class. Their marks, attendance and submissions stay saved.',
        'Yes, delete', async () => {
          try {
            await api(`/api/teacher/classes/${deleteClassBtn.dataset.deleteClass}`, { method: 'DELETE' });
            toast('Class deleted');
            await loadTeacherPortal();
          } catch (e) { toast(e.message); }
        });
      return;
    }
    const publishBtn = event.target.closest('[data-publish-mark]');
    if (publishBtn) {
      const [id, value] = publishBtn.dataset.publishMark.split(':');
      try {
        await api(`/api/teacher/marks/${id}/publish`, {
          method: 'PUT', body: JSON.stringify({ published: value === 'true' })
        });
        toast(value === 'true' ? 'Marks published Student notified' : 'Marks hidden from student');
        await loadTeacherPortal();
      } catch (e) { toast(e.message); }
      return;
    }

    const collectorBtn = event.target.closest('[data-collector]');
    if (collectorBtn) {
      const [action, id] = collectorBtn.dataset.collector.split(':');
      try {
        const r = await api(`/api/admin/collector/staged/${id}/${action}`, { method: 'POST' });
        toast(`Collector: ${r.title} -> ${r.status}`);
        await loadCollector();
      } catch (e) { toast(e.message); }
      return;
    }
    const verifyBtn = event.target.closest('[data-verify-teacher]');
    if (verifyBtn) {
      const [id, value] = verifyBtn.dataset.verifyTeacher.split(':');
      try {
        await api(`/api/admin/teachers/${id}/verify`, {
          method: 'PUT', body: JSON.stringify({ verified: value === 'true' })
        });
        toast(value === 'true' ? 'Teacher approved' : 'Teacher marked pending');
        await loadAdmin();
      } catch (e) { toast(e.message); }
      return;
    }
    const subFile = event.target.closest('[data-sub-file]');
    if (subFile) {
      try {
        const response = await fetch(
          `/api/teacher/assignments/${state.portal.openAssignmentId}/submissions/${subFile.dataset.subFile}/file`,
          { headers: state.token ? { Authorization: `Bearer ${state.token}` } : {} });
        if (!response.ok) throw new Error('Could not open the submitted file.');
        window.open(URL.createObjectURL(await response.blob()), '_blank');
      } catch (e) { toast(e.message); }
      return;
    }
    const att = event.target.closest('[data-attendance]');
    if (att) {
      const [id, value] = att.dataset.attendance.split(':');
      state.portal.attendanceEntries[id] = value === 'true';
      renderAttendanceList();
      return;
    }
    const editMark = event.target.closest('[data-edit-mark]');
    if (editMark) {
      const m = state.portal.marks.marks.find((x) => x.id === Number(editMark.dataset.editMark));
      if (m) {
        $('markId').value = m.id;
        $('markSubject').value = m.subjectName;
        $('markSemester').value = m.semester;
        $('markInternal').value = m.internalMarks == null ? '' : m.internalMarks;
        $('markObtained').value = m.marksObtained;
        $('markTotal').value = m.totalMarks;
        $('markCredits').value = m.credits;
        $('saveMarkBtn').textContent = 'Save marks';
        $('cancelMarkEdit').hidden = false;
        $('markSubject').focus();
      }
      return;
    }
    const deleteMark = event.target.closest('[data-delete-mark]');
    if (deleteMark) {
      askConfirm('Delete these marks?', 'This subject mark record will be removed permanently.',
        'Yes, delete', async () => {
          try {
            await api(`/api/student/marks/${deleteMark.dataset.deleteMark}`, { method: 'DELETE' });
            toast('Marks deleted');
            await loadStudentPortal();
          } catch (error) { toast(error.message); }
        });
      return;
    }
    const viewDoc = event.target.closest('[data-view-doc]');
    if (viewDoc) { await viewDocument(Number(viewDoc.dataset.viewDoc)); return; }
    const deleteDoc = event.target.closest('[data-delete-doc]');
    if (deleteDoc) {
      askConfirm('Delete this document?', 'The saved copy will be removed permanently.',
        'Yes, delete', async () => {
          try {
            await api(`/api/student/documents/${deleteDoc.dataset.deleteDoc}`, { method: 'DELETE' });
            toast('Document deleted');
            await loadStudentPortal();
          } catch (error) { toast(error.message); }
        });
      return;
    }
    const editRoster = event.target.closest('[data-edit-roster]');
    if (editRoster) {
      const r = state.portal.roster.find((x) => x.id === Number(editRoster.dataset.editRoster));
      if (r) {
        $('rosterId').value = r.id;
        $('rosterName').value = r.name;
        $('rosterRoll').value = r.rollNo || '';
        $('rosterClass').value = r.className || '';
        $('rosterEmail').value = r.email || '';
        $('rosterClassSelect').value = r.classId || '';
        $('saveRosterBtn').textContent = 'Save student';
        $('cancelRosterEdit').hidden = false;
        $('rosterName').focus();
      }
      return;
    }
    const deleteRoster = event.target.closest('[data-delete-roster]');
    if (deleteRoster) {
      const r = state.portal.roster.find((x) => x.id === Number(deleteRoster.dataset.deleteRoster));
      askConfirm('Remove this student?',
        `${r ? r.name : 'This student'} and their attendance, assignment and marks records will be removed.`,
        'Yes, remove', async () => {
          try {
            await api(`/api/teacher/roster/${deleteRoster.dataset.deleteRoster}`, { method: 'DELETE' });
            toast('Student removed');
            await loadTeacherPortal();
          } catch (error) { toast(error.message); }
        });
      return;
    }
    const openSubs = event.target.closest('[data-open-submissions]');
    if (openSubs) {
      try { await openSubmissions(Number(openSubs.dataset.openSubmissions)); }
      catch (error) { toast(error.message); }
      return;
    }
    const editAssignment = event.target.closest('[data-edit-assignment]');
    if (editAssignment) {
      const a = state.portal.assignments.find((x) => x.id === Number(editAssignment.dataset.editAssignment));
      if (a) {
        $('assignmentId').value = a.id;
        $('assignmentTitle').value = a.title;
        $('assignmentSubject').value = a.subject || '';
        $('assignmentDue').value = a.dueDate || '';
        $('assignmentMax').value = a.maxMarks;
        $('assignmentClass').value = a.classId || '';
        $('saveAssignmentBtn').textContent = 'Save assignment';
        $('cancelAssignmentEdit').hidden = false;
        $('assignmentTitle').focus();
      }
      return;
    }
    const deleteAssignment = event.target.closest('[data-delete-assignment]');
    if (deleteAssignment) {
      askConfirm('Delete this assignment?', 'The assignment and its submissions will be removed.',
        'Yes, delete', async () => {
          try {
            await api(`/api/teacher/assignments/${deleteAssignment.dataset.deleteAssignment}`, { method: 'DELETE' });
            $('submissionBox').hidden = true;
            toast('Assignment deleted');
            await loadTeacherPortal();
          } catch (error) { toast(error.message); }
        });
      return;
    }
    const editTeacherMark = event.target.closest('[data-edit-teacher-mark]');
    if (editTeacherMark) {
      const m = state.portal.teacherMarks.find((x) => x.id === Number(editTeacherMark.dataset.editTeacherMark));
      if (m) {
        $('teacherMarkId').value = m.id;
        $('teacherMarkStudent').value = m.rosterStudentId;
        $('teacherMarkSubject').value = m.subjectName;
        $('teacherMarkSemester').value = m.semester;
        $('teacherMarkInternal').value = m.internalMarks == null ? '' : m.internalMarks;
        $('teacherMarkObtained').value = m.marksObtained;
        $('teacherMarkTotal').value = m.totalMarks;
        $('teacherMarkCredits').value = m.credits;
        $('saveTeacherMarkBtn').textContent = 'Save marks';
        $('cancelTeacherMarkEdit').hidden = false;
        $('teacherMarkSubject').focus();
      }
      return;
    }
    const deleteTeacherMark = event.target.closest('[data-delete-teacher-mark]');
    if (deleteTeacherMark) {
      askConfirm('Delete these marks?', 'This mark record will be removed permanently.',
        'Yes, delete', async () => {
          try {
            await api(`/api/teacher/marks/${deleteTeacherMark.dataset.deleteTeacherMark}`, { method: 'DELETE' });
            toast('Marks deleted');
            await loadTeacherPortal();
          } catch (error) { toast(error.message); }
        });
    }
  });
}


/* ================= Question Bank & Previous Year Papers ================= */

const qb = { level: 'COLLEGE', tab: 'papers', quiz: [], page: 0, totalPages: 0 };

function qbGrad(subject) {
  let h = 0;
  for (const ch of String(subject || 'Study')) h = (h * 31 + ch.charCodeAt(0)) % 8;
  return `qb-grad-${h}`;
}

function qbReadBadge(p) {
  if (p.extractionStatus === 'SUCCESS' || p.extractionStatus === 'SUCCESS_OCR') return '<span class="qb-badge read-ok"> AI readable</span>';
  if (p.extractionStatus === 'PARTIAL') return '<span class="qb-badge read-partial"> Partially readable</span>';
  if (p.extractionStatus === 'FAILED_SCANNED_OR_CORRUPT') return '<span class="qb-badge read-failed"> Scanned/unreadable</span>';
  if (p.extractionStatus === 'SKIPPED_TOO_LARGE') return '<span class="qb-badge read-partial"> Large file — view original</span>';
  return '';
}

function qbStatusBadge(item) {
  if (item.status === 'PENDING') return '<span class="qb-badge pending">⏳ Pending approval</span>';
  if (item.status === 'REJECTED') return '<span class="qb-badge rejected"> Rejected</span>';
  return item.verified ? '<span class="qb-badge"> Verified</span>' : '';
}

function qbPaperCard(p, mine) {
  const where = p.academicLevel === 'SCHOOL'
    ? ` School${p.classLevel ? ' · Class ' + p.classLevel : ''}`
    : ` College${p.course ? ' · ' + escapeHtml(p.course) : ''}${p.semester ? ' · Sem ' + p.semester : ''}${p.department ? ' · ' + escapeHtml(p.department) : ''}`;
  return `<article class="qb-paper-card ${qbGrad(p.subject)}" data-qb-card="${p.id}" title="Tap to open this paper">
    <h3>${escapeHtml(p.title)}</h3>
    <div>${qbStatusBadge(p)} ${qbReadBadge(p)}</div>
    <div class="qb-meta"><strong>${escapeHtml(p.subject)}</strong>${p.subjectCode ? ' (' + escapeHtml(p.subjectCode) + ')' : ''} · ${escapeHtml(p.examType)} · ${p.year}</div>
    <div class="qb-meta">${where}${p.institution ? ' · ' + escapeHtml(p.institution) : ''}</div>
    <div class="qb-meta">By ${escapeHtml(p.uploadedByName)} · ${p.viewCount} · ⬇ ${p.downloadCount}${p.board ? ' · ' + escapeHtml(p.board) : ''}${p.regulation ? ' · ' + escapeHtml(p.regulation) : ''}</div>
    ${p.sourceUrl ? `<div class="qb-meta">Source: <a href="${escapeHtml(p.sourceUrl)}" target="_blank" rel="noopener noreferrer">${escapeHtml(p.sourceUrl)}</a></div>` : ''}
    <div class="qb-actions">
      <button type="button" data-qb-view="${p.id}"> View</button>
      <button type="button" data-qb-download="${p.id}">⬇ Download</button>
      <button type="button" data-qb-read="${p.id}"> AI Read</button>
      <button type="button" data-qb-generate="${p.id}"> Generate practice</button>
      <button type="button" data-qb-bookmark="${p.id}" aria-pressed="${!!p.bookmarked}" aria-label="${p.bookmarked ? 'Remove bookmark' : 'Bookmark this paper'}"><svg class="icon" viewBox="0 0 24 24" fill="${p.bookmarked ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z"/></svg> ${p.bookmarked ? 'Bookmarked' : 'Bookmark'}</button>
      <button type="button" data-qb-report="${p.id}">Report incorrect</button>
      ${mine ? `<button type="button" class="qb-del" data-qb-delete-paper="${p.id}">Delete</button>` : ''}
    </div>
  </article>`;
}

function qbQuestionCard(q, mine) {
  const opts = (q.options || []).map((o, i) =>
    `<div>${'ABCD'[i] || i + 1}. ${escapeHtml(o)}</div>`).join('');
  return `<article class="qb-question">
    <div class="qb-qmeta"><span class="pill">${escapeHtml(q.subject)}</span>
      ${q.topic ? `<span class="pill">${escapeHtml(q.topic)}</span>` : ''}
      <span class="pill">${escapeHtml(q.difficulty)}</span><span class="pill">${escapeHtml(q.type)}</span>
      ${q.year ? `<span class="pill">${q.year}</span>` : ''} ${qbStatusBadge(q)}</div>
    <strong>${escapeHtml(q.questionText)}</strong>
    ${opts}
    <div><button class="small-btn" type="button" data-qb-answer="${q.id}">Show answer</button>
    ${mine ? `<button class="small-btn danger" type="button" data-qb-delete-question="${q.id}">Delete</button>` : ''}</div>
    <div class="qb-answer" id="qb-answer-${q.id}" hidden>
      <strong>Answer:</strong> ${escapeHtml(q.correctAnswer || '—')}
      ${q.explanation ? `<br><span class="muted">${escapeHtml(q.explanation)}</span>` : ''}
    </div>
  </article>`;
}

async function qbOpenFile(id, download) {
  // Open the tab synchronously inside the tap, otherwise mobile Chrome
  // popup-blocks window.open() called after the async fetch.
  const win = download ? null : window.open('', '_blank');
  if (win) win.document.write('Opening paper…');
  try {
    const res = await fetch(`/api/question-bank/papers/${id}/${download ? 'download' : 'view'}`, {
      headers: state.token ? { Authorization: `Bearer ${state.token}` } : {}
    });
    if (!res.ok) { if (win) win.close(); toast('Could not open this paper.'); return; }
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    if (download) {
      const a = document.createElement('a');
      a.href = url; a.download = 'question-paper'; a.click();
    } else if (win) {
      win.location.href = url;
    } else {
      window.location.href = url; // popup blocked: open in same tab
    }
    setTimeout(() => URL.revokeObjectURL(url), 60000);
  } catch (e) {
    if (win) win.close();
    toast('Could not open this paper.');
  }
}

async function loadQbPapers(keepPage, fromSearch) {
  if (!keepPage) qb.page = 0;
  const params = new URLSearchParams();
  params.set('page', qb.page); params.set('size', 12);
  if (qb.level) params.set('level', qb.level);
  const q = $('qbSearch').value.trim(); if (q) params.set('q', q);
  params.set('sort', 'recent');
  if (qb.level === 'SCHOOL') {
    if ($('qbClass').value) params.set('classLevel', $('qbClass').value);
    if ($('qbBoard').value) params.set('board', $('qbBoard').value);
  } else if (qb.level === 'COLLEGE') {
    const code = $('qbSubjectCode').value.trim();
    if (code) params.set('subjectCode', code);
    if ($('qbDepartment').value) params.set('department', $('qbDepartment').value);
    if ($('qbSemester').value) params.set('semester', $('qbSemester').value);
    if ($('qbYear').value) params.set('year', $('qbYear').value);
    if ($('qbSession').value) params.set('session', $('qbSession').value);
    if ($('qbRegulation').value) params.set('regulation', $('qbRegulation').value);
  }
  const result = await api(`/api/question-bank/papers?${params}`);
  const papers = result.papers || [];
  qb.totalPages = result.totalPages || 0;
  const isR2025 = qb.level === 'COLLEGE' && $('qbRegulation').value === 'Regulation 2025';
  $('qbPapers').innerHTML = papers.length
    ? papers.map((p) => qbPaperCard(p, false)).join('')
    : (isR2025
      ? '<p class="muted">Regulation 2025 is added. No official Regulation 2025 question papers are available in the Anna University library yet, so this list is empty for now. First-year subjects include MA25C01 Applied Calculus, EN25C01 English Essentials – I, PH25C01 Applied Physics – I, CY25C01 Applied Chemistry – I and CS25C01 Computer Programming: C. Papers will appear here when the university publishes them or a teacher/admin uploads a genuine paper.</p>'
      : '<p class="muted">No papers found for this search yet — this category is currently unavailable.</p>');
  $('qbPager').hidden = qb.totalPages <= 1;
  $('qbPageInfo').textContent = `Page ${qb.page + 1} of ${Math.max(qb.totalPages, 1)} · ${result.total} papers`;
  $('qbPrevPage').disabled = qb.page <= 0;
  $('qbNextPage').disabled = qb.page + 1 >= qb.totalPages;
  if (fromSearch) {
    $('qbRecentCard').hidden = true;
    $('qbBookmarksCard').hidden = true;
    $('qbResultsCard').scrollIntoView({ behavior: 'smooth', block: 'start' });
  } else {
    await loadQbRecentBookmarks();
  }
}

async function loadQbRecentBookmarks() {
  const [recent, bookmarks] = await Promise.all([
    api('/api/question-bank/papers/recent'), api('/api/question-bank/papers/bookmarks')]);
  $('qbRecentCard').hidden = !recent.length;
  $('qbRecent').innerHTML = recent.map((p) => qbPaperCard(p, false)).join('');
  $('qbBookmarksCard').hidden = !bookmarks.length;
  $('qbBookmarks').innerHTML = bookmarks.map((p) => qbPaperCard(p, false)).join('');
}

async function loadQbQuestions() {
  const params = new URLSearchParams();
  const q = $('qbQSearch').value.trim(); if (q) params.set('q', q);
  if ($('qbQSubject').value.trim()) params.set('subject', $('qbQSubject').value.trim());
  if ($('qbQDifficulty').value) params.set('difficulty', $('qbQDifficulty').value);
  if ($('qbQType').value) params.set('type', $('qbQType').value);
  const questions = await api(`/api/question-bank/questions?${params}`);
  $('qbQuestions').innerHTML = questions.length
    ? questions.map((x) => qbQuestionCard(x, false)).join('')
    : '<p class="muted">No questions yet. Add the first one below!</p>';
}

async function loadQbMine() {
  const [papers, questions] = await Promise.all([
    api('/api/question-bank/papers/mine'), api('/api/question-bank/questions/mine')]);
  $('qbMyPapers').innerHTML = papers.length
    ? papers.map((p) => qbPaperCard(p, true)).join('')
    : '<p class="muted">You have not uploaded any papers yet.</p>';
  $('qbMyQuestions').innerHTML = questions.length
    ? questions.map((x) => qbQuestionCard(x, true)).join('')
    : '<p class="muted">You have not added any questions yet.</p>';
}

async function loadQbAdmin() {
  const [data, reports] = await Promise.all([
    api('/api/question-bank/admin/pending'), api('/api/question-bank/admin/reports')]);
  $('qbReports').innerHTML = reports.length
    ? reports.map((r) => `<div class="qb-question"><strong>${escapeHtml(r.paperTitle)}</strong>
        <span class="muted">reported by ${escapeHtml(r.reportedByName)} · ${escapeHtml(r.status)}</span>
        <div>${escapeHtml(r.reason)}</div>
        ${r.status === 'OPEN' ? `<button class="small-btn" type="button" data-qb-resolve-report="${r.id}">Mark resolved</button>` : ''}</div>`).join('')
    : '<p class="muted">No reports.</p>';
  $('qbPendingPapers').innerHTML = data.papers.length
    ? data.papers.map((p) => qbPaperCard(p, false) +
        `<div class="portal-form-actions"><button class="btn btn-primary" type="button" data-qb-approve-paper="${p.id}"> Approve</button><button class="btn btn-danger" type="button" data-qb-reject-paper="${p.id}"> Reject</button></div>`).join('')
    : '<p class="muted">No pending papers.</p>';
  $('qbPendingQuestions').innerHTML = data.questions.length
    ? data.questions.map((x) => qbQuestionCard(x, false) +
        `<div class="portal-form-actions"><button class="btn btn-primary" type="button" data-qb-approve-question="${x.id}"> Approve</button><button class="btn btn-danger" type="button" data-qb-reject-question="${x.id}"> Reject</button></div>`).join('')
    : '<p class="muted">No pending questions.</p>';
}

async function loadQbHistory() {
  const rows = await api('/api/question-bank/quiz/history');
  $('qbQuizHistory').innerHTML = rows.length
    ? rows.map((r) => `<div class="qb-question"><strong>${r.correct}/${r.total} · ${r.percent}%</strong>
        <span class="muted">${escapeHtml(r.subject || 'All subjects')}${r.difficulty ? ' · ' + escapeHtml(r.difficulty) : ''} · ${new Date(r.createdAt).toLocaleString()}</span></div>`).join('')
    : '<p class="muted">No attempts yet. Start your first mock test!</p>';
}

async function loadQuestionBank() {
  const role = (state.student && state.student.role) || 'STUDENT';
  $('qbAdminTab').hidden = role !== 'ADMIN';
  const canUploadPapers = role === 'TEACHER' || role === 'ADMIN';
  $('qbUploadCard').hidden = !canUploadPapers;
  $('qbMineTab').hidden = !canUploadPapers;
  if (!canUploadPapers && qb.tab === 'mine') qb.tab = 'papers';
  if (qb.tab === 'papers') await loadQbPapers();
  if (qb.tab === 'questions') await loadQbQuestions();
  if (qb.tab === 'mine') await loadQbMine();
  if (qb.tab === 'quiz') await loadQbHistory();
  if (qb.tab === 'admin' && role === 'ADMIN') await loadQbAdmin();
  if (qb.tab === 'generator') await loadGenSaved();
}

function qbShowTab(tab) {
  qb.tab = tab;
  document.querySelectorAll('[data-qb-tab]').forEach((b) =>
    b.classList.toggle('active', b.dataset.qbTab === tab));
  ['papers', 'questions', 'quiz', 'ai', 'generator', 'mine', 'admin'].forEach((name) => {
    $(`qb-pane-${name}`).hidden = name !== tab;
  });
  loadQuestionBank().catch((e) => toast(e.message));
}

function qbApplyLevel() {
  document.querySelectorAll('[data-qb-level]').forEach((b) =>
    b.classList.toggle('active', b.dataset.qbLevel === qb.level));
  document.querySelectorAll('[data-qb-school]').forEach((el) => { el.hidden = qb.level !== 'SCHOOL'; });
  document.querySelectorAll('[data-qb-college]').forEach((el) => { el.hidden = qb.level !== 'COLLEGE'; });
  $('qbSearchLabel').textContent = qb.level === 'SCHOOL' ? 'Subject' : 'Subject title';
  $('qbSearch').placeholder = '';
}

async function qbAiCall(path, button) {
  const subject = $('qbAiSubject').value.trim();
  if (!subject) { toast('Please enter the subject first.'); return; }
  await withAiLoading(button, 'Thinking…', async () => {
    const data = await api(path, {
      method: 'POST',
      body: JSON.stringify({
        subject,
        topic: $('qbAiTopic').value.trim() || null,
        semester: $('qbAiSem').value ? Number($('qbAiSem').value) : null,
        classLevel: $('qbAiClass').value ? Number($('qbAiClass').value) : null,
        question: $('qbAiQuestion').value.trim() || null
      })
    });
    showAiBadge('qbAiBadge', data.aiPowered);
    $('qbAiOutput').hidden = false;
    $('qbAiOutput').innerHTML = aiTextHtml(data.text);
  });
}

/* ---- AI PDF Reader ---- */
const qbReader = { paperId: null, questions: [], lastQuestion: '' };

async function qbOpenReader(id) {
  const data = await api(`/api/question-bank/papers/${id}/text`);
  qbReader.paperId = data.paperId;
  qbReader.questions = data.questions || [];
  $('qbReader').hidden = false;
  $('qbReaderTitle').textContent = ` ${data.title}`;
  const icon = data.extractionStatus === 'SUCCESS' ? ''
    : data.extractionStatus === 'PARTIAL' ? '' : '';
  $('qbReaderStatus').textContent = `${icon} ${data.extractionMessage || ''}`
    + (data.pageEstimate ? ` · ~${data.pageEstimate} page(s)` : '')
    + ` · ${qbReader.questions.length} question(s) detected`;
  $('qbReaderText').textContent = data.extractedText || '(no text extracted)';
  if (data.extractionStatus === 'FAILED_SCANNED_OR_CORRUPT') {
    $('qbReaderStatus').textContent += ' This paper is still saved and downloadable. '
      + 'For AI reading, upload a text-based PDF (typed/exported, not a scan/photo) '
      + 'or type the questions manually in Practice Questions.';
  }
  $('qbReaderOutput').hidden = true;
  $('qbReaderQuestions').innerHTML = qbReader.questions.length
    ? qbReader.questions.map((q, i) => `<article class="qb-question">
        <strong>${escapeHtml(q)}</strong>
        <div class="portal-form-actions">
          <button class="small-btn" type="button" data-qb-explain="${i}" data-style="short"> Explain (short)</button>
          <button class="small-btn" type="button" data-qb-explain="${i}" data-style="long"> Explain (long)</button>
        </div></article>`).join('')
    : '<p class="muted">No numbered questions detected in the extracted text.</p>';
  $('qbReader').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function qbReaderAi(button, call) {
  await withAiLoading(button, 'Thinking…', async () => {
    const data = await call();
    $('qbReaderOutput').hidden = false;
    $('qbReaderOutput').innerHTML = aiTextHtml(data.text || data.summary || '');
    $('qbReaderOutput').scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  });
}


/* ---- AI Question Paper Generator (Section 1) ---- */
const gen = { paper: null, showAnswers: false };

function genRender() {
  const paper = gen.paper;
  $('genPaperCard').hidden = !paper;
  if (!paper) return;
  $('genPaperTitle').textContent = paper.title;
  const total = paper.questions.reduce((sum, q) => sum + (q.marks || 0), 0);
  $('genPaperMeta').textContent = `${paper.questions.length} questions · ${total} marks`;
  $('genQuestions').innerHTML = paper.questions.map((q, i) => `
    <article class="gen-question">
      <div class="gen-q-head">
        <strong>Q${i + 1}</strong>
        <span class="badge">${escapeHtml(q.type || '')} · ${q.marks} marks · ${escapeHtml(q.difficulty || '')}</span>
        <span class="muted">${escapeHtml(q.source || '')}</span>
        <span class="gen-q-tools">
          <button class="small-btn" type="button" data-gen-up="${i}" aria-label="Move question ${i + 1} up">↑</button>
          <button class="small-btn" type="button" data-gen-down="${i}" aria-label="Move question ${i + 1} down">↓</button>
          <button class="small-btn" type="button" data-gen-delete="${i}" aria-label="Delete question ${i + 1}">Delete</button>
        </span>
      </div>
      <textarea class="gen-q-text" data-gen-text="${i}" rows="2" aria-label="Question ${i + 1} text">${escapeHtml(q.text)}</textarea>
      ${(q.options && q.options.length) ? `<ol class="gen-options" type="A">${q.options.map((o) => `<li>${escapeHtml(o)}</li>`).join('')}</ol>` : ''}
    </article>`).join('');
  $('genAnswers').hidden = !gen.showAnswers;
  $('genToggleAnswers').textContent = gen.showAnswers ? 'Hide answers' : 'Show answers';
  $('genToggleAnswers').setAttribute('aria-pressed', String(gen.showAnswers));
  $('genAnswers').innerHTML = '<h3>Answer key &amp; explanations</h3>' + paper.questions.map((q, i) => `
    <article class="gen-question"><strong>Q${i + 1} answer:</strong> ${escapeHtml(q.answer || 'Not provided')}
    ${q.explanation ? `<p class="muted">${escapeHtml(q.explanation)}</p>` : ''}</article>`).join('');
}

function genSyncEdits() {
  if (!gen.paper) return;
  document.querySelectorAll('[data-gen-text]').forEach((el) => {
    gen.paper.questions[Number(el.dataset.genText)].text = el.value;
  });
}

function genShowResult(data) {
  gen.paper = data;
  gen.showAnswers = false;
  showAiBadge('genAiBadge', data.aiPowered);
  $('genSourceNote').hidden = !data.sourceNote;
  $('genSourceNote').textContent = data.sourceNote || '';
  $('genRepeated').innerHTML = (data.repeatedTopics && data.repeatedTopics.length)
    ? '<p><strong>Repeated topics in stored previous-year papers:</strong> '
      + data.repeatedTopics.map((r) => `${escapeHtml(r.topic)} (${r.years.join(', ')})`).join(' · ') + '</p>'
    : '';
  genRender();
  $('genPaperCard').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

async function loadGenSaved() {
  const saved = await api('/api/question-bank/generator/saved');
  $('genSaved').innerHTML = saved.length ? saved.map((p) => `
    <div class="mini-row"><span><strong>${escapeHtml(p.title)}</strong>
      <span class="muted">${escapeHtml(p.subject)} · ${p.questionCount} questions · ${p.totalMarks} marks</span></span>
      <span><button class="small-btn" type="button" data-gen-open="${p.id}">Open</button>
      <button class="small-btn" type="button" data-gen-remove="${p.id}">Delete</button></span></div>`).join('')
    : '<p class="muted">No saved papers yet. Generate one above and tap Save paper.</p>';
}

function bindGenerator() {
  $('genLevel').addEventListener('change', () => {
    const school = $('genLevel').value === 'SCHOOL';
    $('genClassWrap').hidden = !school;
    $('genSemWrap').hidden = school;
  });
  $('genCountSel').addEventListener('change', () => {
    $('genCustomWrap').hidden = $('genCountSel').value !== 'custom';
  });
  $('genGenerate').addEventListener('click', async () => {
    const subject = $('genSubject').value.trim();
    if (!subject) { toast('Please enter the subject first.'); return; }
    const count = $('genCountSel').value === 'custom'
      ? Number($('genCountCustom').value) : Number($('genCountSel').value);
    await withAiLoading($('genGenerate'), 'Generating…', async () => {
      const data = await api('/api/question-bank/generator/generate', {
        method: 'POST',
        body: JSON.stringify({
          level: $('genLevel').value, subject,
          topic: $('genTopic').value.trim() || null,
          semester: $('genSem').value ? Number($('genSem').value) : null,
          classLevel: $('genClass').value ? Number($('genClass').value) : null,
          difficulty: $('genDifficulty').value, count,
          marksPerQuestion: $('genMarksEach').value ? Number($('genMarksEach').value) : null,
          totalMarks: $('genTotalMarks').value ? Number($('genTotalMarks').value) : null,
          type: $('genType').value, length: $('genLength').value
        })
      });
      genShowResult(data);
      toast('Question paper generated');
    }).catch((e) => toast(e.message));
  });
  $('genReduce').addEventListener('click', async () => {
    if (!gen.paper) return;
    genSyncEdits();
    try {
      const data = await api('/api/question-bank/generator/reduce', {
        method: 'POST',
        body: JSON.stringify({ subject: gen.paper.subject, questions: gen.paper.questions,
          keepCount: Number($('genKeepCount').value) })
      });
      genShowResult({ ...gen.paper, ...data, title: gen.paper.title + ' (most important)' });
      toast('Paper reduced to most important questions');
    } catch (e) { toast(e.message); }
  });
  $('genToggleAnswers').addEventListener('click', () => {
    genSyncEdits(); gen.showAnswers = !gen.showAnswers; genRender();
  });
  $('genSave').addEventListener('click', async () => {
    if (!gen.paper) return;
    genSyncEdits();
    try {
      await api('/api/question-bank/generator/save', {
        method: 'POST',
        body: JSON.stringify({ title: gen.paper.title, subject: gen.paper.subject,
          level: gen.paper.level, difficulty: gen.paper.difficulty, length: gen.paper.length,
          questions: gen.paper.questions })
      });
      toast('Paper saved to My saved papers');
      await loadGenSaved();
    } catch (e) { toast(e.message); }
  });
  $('genPrint').addEventListener('click', () => { genSyncEdits(); genRender(); window.print(); });
  $('genPdf').addEventListener('click', async () => {
    if (!gen.paper) return;
    genSyncEdits();
    try {
      const res = await fetch('/api/question-bank/generator/pdf', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json',
          ...(state.token ? { Authorization: `Bearer ${state.token}` } : {}) },
        body: JSON.stringify({ title: gen.paper.title, subject: gen.paper.subject,
          questions: gen.paper.questions, includeAnswers: gen.showAnswers })
      });
      if (!res.ok) throw new Error('PDF download failed.');
      const blob = await res.blob();
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = 'studyflow-question-paper.pdf';
      a.click();
      URL.revokeObjectURL(a.href);
    } catch (e) { toast(e.message); }
  });
  $('genQuestions').addEventListener('click', (event) => {
    if (!gen.paper) return;
    genSyncEdits();
    const up = event.target.closest('[data-gen-up]');
    const down = event.target.closest('[data-gen-down]');
    const del = event.target.closest('[data-gen-delete]');
    const qs = gen.paper.questions;
    if (up && Number(up.dataset.genUp) > 0) {
      const i = Number(up.dataset.genUp); [qs[i - 1], qs[i]] = [qs[i], qs[i - 1]]; genRender();
    } else if (down && Number(down.dataset.genDown) < qs.length - 1) {
      const i = Number(down.dataset.genDown); [qs[i + 1], qs[i]] = [qs[i], qs[i + 1]]; genRender();
    } else if (del) {
      qs.splice(Number(del.dataset.genDelete), 1); genRender();
    }
  });
  $('genSaved').addEventListener('click', async (event) => {
    const open = event.target.closest('[data-gen-open]');
    const remove = event.target.closest('[data-gen-remove]');
    try {
      if (open) genShowResult(await api(`/api/question-bank/generator/saved/${open.dataset.genOpen}`));
      if (remove) {
        await api(`/api/question-bank/generator/saved/${remove.dataset.genRemove}`, { method: 'DELETE' });
        toast('Saved paper deleted'); await loadGenSaved();
      }
    } catch (e) { toast(e.message); }
  });
}

function bindQuestionBank() {
  for (let c = 10; c <= 12; c++) $('qbClass').insertAdjacentHTML('beforeend', `<option value="${c}">Class ${c}</option>`);
  for (let s = 1; s <= 8; s++) $('qbSemester').insertAdjacentHTML('beforeend', `<option value="${s}">Semester ${s}</option>`);
  for (let y = new Date().getFullYear(); y >= new Date().getFullYear() - 10; y--)
    $('qbYear').insertAdjacentHTML('beforeend', `<option value="${y}">${y}</option>`);
  ['qbSearch', 'qbSubjectCode'].forEach((id) => $(id).addEventListener('keydown', (e) => {
    if (e.key === 'Enter') { e.preventDefault(); loadQbPapers(false, true).catch((err) => toast(err.message)); }
  }));
  $('qbUpYear').value = new Date().getFullYear();
  qbApplyLevel();

  document.querySelectorAll('[data-qb-tab]').forEach((b) =>
    b.addEventListener('click', () => qbShowTab(b.dataset.qbTab)));
  document.querySelectorAll('[data-qb-level]').forEach((b) =>
    b.addEventListener('click', () => {
      qb.level = b.dataset.qbLevel; qbApplyLevel();
      loadQbPapers().catch((e) => toast(e.message));
    }));
  $('qbSearchBtn').addEventListener('click', () => loadQbPapers(false, true).catch((e) => toast(e.message)));
  $('qbPrevPage').addEventListener('click', () => { if (qb.page > 0) { qb.page--; loadQbPapers(true).catch((e) => toast(e.message)); } });
  $('qbNextPage').addEventListener('click', () => { if (qb.page + 1 < qb.totalPages) { qb.page++; loadQbPapers(true).catch((e) => toast(e.message)); } });
  $('qbQSearchBtn').addEventListener('click', () => loadQbQuestions().catch((e) => toast(e.message)));
  $('qbUpLevel').addEventListener('change', () => {
    const school = $('qbUpLevel').value === 'SCHOOL';
    document.querySelectorAll('[data-qb-up-school]').forEach((el) => { el.hidden = !school; });
    document.querySelectorAll('[data-qb-up-college]').forEach((el) => { el.hidden = school; });
  });

  $('qbUploadForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    $('qbUploadError').textContent = '';
    const form = new FormData();
    form.append('file', $('qbUpFile').files[0]);
    form.append('title', $('qbUpTitle').value.trim());
    form.append('academicLevel', $('qbUpLevel').value);
    form.append('institution', $('qbUpInstitution').value.trim());
    form.append('department', $('qbUpDept').value.trim());
    if ($('qbUpClass').value) form.append('classLevel', $('qbUpClass').value);
    form.append('course', $('qbUpCourse').value);
    if ($('qbUpSem').value) form.append('semester', $('qbUpSem').value);
    form.append('subject', $('qbUpSubject').value.trim());
    form.append('subjectCode', $('qbUpCode').value.trim());
    form.append('examType', $('qbUpExamType').value);
    form.append('year', $('qbUpYear').value);
    form.append('board', $('qbUpBoard').value);
    form.append('sourceUrl', $('qbUpSource').value.trim());
    form.append('regulation', $('qbUpRegulation').value.trim());
    try {
      const res = await fetch('/api/question-bank/papers', {
        method: 'POST', body: form,
        headers: state.token ? { Authorization: `Bearer ${state.token}` } : {}
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(data.error || 'Upload failed.');
      toast(data.status === 'PENDING'
        ? 'Paper uploaded! It will appear after admin approval. ⏳'
        : 'Paper uploaded and verified');
      event.target.reset();
      $('qbUpYear').value = new Date().getFullYear();
      await loadQbPapers();
    } catch (error) { $('qbUploadError').textContent = error.message; }
  });

  $('qbQuestionForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    $('qbQuestionError').textContent = '';
    try {
      const data = await api('/api/question-bank/questions', {
        method: 'POST',
        body: JSON.stringify({
          subject: $('qbAddSubject').value.trim(),
          topic: $('qbAddTopic').value.trim() || null,
          academicLevel: $('qbAddLevel').value,
          difficulty: $('qbAddDifficulty').value,
          type: $('qbAddType').value,
          questionText: $('qbAddText').value.trim(),
          options: $('qbAddOptions').value.split('\n').map((s) => s.trim()).filter(Boolean),
          correctAnswer: $('qbAddAnswer').value.trim() || null,
          explanation: $('qbAddExplanation').value.trim() || null,
          year: $('qbAddYear').value ? Number($('qbAddYear').value) : null
        })
      });
      toast(data.status === 'PENDING'
        ? 'Question added! It will appear after admin approval. ⏳'
        : 'Question added and verified');
      event.target.reset();
      await loadQbQuestions();
    } catch (error) { $('qbQuestionError').textContent = error.message; }
  });

  $('qbQuizStart').addEventListener('click', async () => {
    try {
      qb.quiz = await api('/api/question-bank/quiz/start', {
        method: 'POST',
        body: JSON.stringify({
          subject: $('qbQuizSubject').value.trim() || null,
          difficulty: $('qbQuizDifficulty').value || null,
          count: Number($('qbQuizCount').value) || 10
        })
      });
      $('qbQuizResult').hidden = true;
      if (!qb.quiz.length) {
        $('qbQuizBox').innerHTML = '<p class="muted">No MCQ questions found for this choice. Add questions in Practice first.</p>';
        $('qbQuizSubmit').hidden = true;
        return;
      }
      $('qbQuizBox').innerHTML = qb.quiz.map((q, i) => `<article class="qb-question">
        <strong>Q${i + 1}. ${escapeHtml(q.questionText)}</strong>
        ${(q.options || []).map((o) => `<label><input type="radio" name="qb-quiz-${q.id}" value="${escapeHtml(o)}" /> ${escapeHtml(o)}</label>`).join('')}
      </article>`).join('');
      $('qbQuizSubmit').hidden = false;
      startQuizTimer(Number($('qbQuizMinutes').value) || 0);
    } catch (error) { toast(error.message); }
  });

  window.startQuizTimer = function (minutes) {
    clearInterval(window.qbQuizTimerId);
    const el = $('qbQuizTimer');
    if (!minutes) { el.textContent = ''; return; }
    let left = minutes * 60;
    const tick = () => {
      el.textContent = `Time left ${String(Math.floor(left / 60)).padStart(2, '0')}:${String(left % 60).padStart(2, '0')}`;
      if (left <= 0) { clearInterval(window.qbQuizTimerId); el.textContent = 'Time up — submitting'; $('qbQuizSubmit').click(); }
      left--;
    };
    tick(); window.qbQuizTimerId = setInterval(tick, 1000);
  };
  $('qbQuizSubmit').addEventListener('click', async () => {
    clearInterval(window.qbQuizTimerId); $('qbQuizTimer').textContent = '';
    try {
      const answers = qb.quiz.map((q) => {
        const picked = document.querySelector(`input[name="qb-quiz-${q.id}"]:checked`);
        return { questionId: q.id, answer: picked ? picked.value : '' };
      });
      const result = await api('/api/question-bank/quiz/submit', {
        method: 'POST',
        body: JSON.stringify({
          subject: $('qbQuizSubject').value.trim() || null,
          difficulty: $('qbQuizDifficulty').value || null,
          answers
        })
      });
      $('qbQuizResult').hidden = false;
      $('qbQuizResult').innerHTML = aiTextHtml(
        ` Score: ${result.correct}/${result.total} (${result.percent}%)\n\n` + result.review.join('\n'));
      $('qbQuizSubmit').hidden = true;
      await loadQbHistory();
    } catch (error) { toast(error.message); }
  });

  $('qbAiPractice').addEventListener('click', (e) => qbAiCall('/api/question-bank/ai/practice-questions', e.currentTarget));
  $('qbAiRepeated').addEventListener('click', (e) => qbAiCall('/api/question-bank/ai/repeated-topics', e.currentTarget));
  $('qbAiMock').addEventListener('click', (e) => qbAiCall('/api/question-bank/ai/mock-test', e.currentTarget));
  $('qbAiExplain').addEventListener('click', (e) => qbAiCall('/api/question-bank/ai/explain', e.currentTarget));

  $('qbReaderClose').addEventListener('click', () => { $('qbReader').hidden = true; });
  $('qbReaderAnalyze').addEventListener('click', (e) => {
    if (!qbReader.paperId) return;
    qbReaderAi(e.currentTarget, async () => {
      const a = await api(`/api/question-bank/papers/${qbReader.paperId}/analysis`);
      const repeated = (a.repeatedTopics || []).map((r) =>
        `• ${r.topic} — appeared in ${r.years.join(', ')} (${r.paperCount} papers)`).join('\n');
      return { text: `${a.summary}\n\n Important topics: ${(a.importantTopics || []).join(', ') || 'none detected'}`
        + `\n\n Repeated across years (${a.papersCompared} papers compared):\n${repeated || 'Not enough extracted papers yet.'}` };
    }).catch((err) => toast(err.message));
  });
  $('qbReaderGenerate').addEventListener('click', (e) => {
    if (!qbReader.paperId) return;
    qbReaderAi(e.currentTarget, () => api('/api/question-bank/ai/generate-practice', {
      method: 'POST',
      body: JSON.stringify({
        paperId: qbReader.paperId, format: $('qbGenFormat').value,
        difficulty: $('qbGenDifficulty').value, count: 10
      })
    })).catch((err) => toast(err.message));
  });
  $('qbReaderOcr').addEventListener('click', async (e) => {
    if (!qbReader.paperId) return;
    const btn = e.currentTarget; btn.disabled = true; btn.textContent = 'AI OCR reading…';
    try {
      const data = await api(`/api/question-bank/papers/${qbReader.paperId}/ocr`, { method: 'POST' });
      toast(data.extractionStatus === 'SUCCESS_OCR' || data.extractionStatus === 'PARTIAL'
        ? 'AI OCR finished' : 'AI OCR could not read this paper');
      await qbOpenReader(qbReader.paperId);
      await loadQbPapers();
    } catch (err) { toast(err.message); }
    btn.disabled = false; btn.textContent = 'AI OCR Read';
  });
  $('qbReaderReextract').addEventListener('click', async () => {
    if (!qbReader.paperId) return;
    try {
      await api(`/api/question-bank/papers/${qbReader.paperId}/extract`, { method: 'POST' });
      toast('Paper re-read');
      await qbOpenReader(qbReader.paperId);
      await loadQbPapers();
    } catch (err) { toast(err.message); }
  });
  $('qbAiWeak').addEventListener('click', (e) => {
    withAiLoading(e.currentTarget, 'Thinking…', async () => {
      const data = await api('/api/question-bank/ai/weak-topics');
      showAiBadge('qbAiBadge', data.aiPowered);
      $('qbAiOutput').hidden = false;
      $('qbAiOutput').innerHTML = aiTextHtml(data.text);
    }).catch((err) => toast(err.message));
  });

  document.addEventListener('click', async (event) => {
    const read = event.target.closest('[data-qb-read]');
    if (read) {
      qbShowTab('papers');
      qbOpenReader(read.dataset.qbRead).catch((err) => toast(err.message));
    }
    const explain = event.target.closest('[data-qb-explain]');
    if (explain) {
      const question = qbReader.questions[Number(explain.dataset.qbExplain)] || '';
      qbReader.lastQuestion = question;
      qbReaderAi(explain, () => api('/api/question-bank/ai/explain-question', {
        method: 'POST',
        body: JSON.stringify({
          paperId: qbReader.paperId, question,
          style: explain.dataset.style,
          followUp: $('qbFollowUp').value.trim() || null
        })
      })).catch((err) => toast(err.message));
    }
    const bookmark = event.target.closest('[data-qb-bookmark]');
    if (bookmark) {
      try {
        const r = await api(`/api/question-bank/papers/${bookmark.dataset.qbBookmark}/bookmark`, { method: 'POST' });
        toast(r.bookmarked ? 'Bookmarked' : 'Bookmark removed');
        await loadQuestionBank();
      } catch (error) { toast(error.message); }
    }
    const generate = event.target.closest('[data-qb-generate]');
    if (generate) {
      qbShowTab('papers');
      try {
        toast('Opening paper and generating practice…');
        await qbOpenReader(generate.dataset.qbGenerate);
        $('qbReaderGenerate').click();
      } catch (error) { toast(error.message); }
    }
    const report = event.target.closest('[data-qb-report]');
    if (report) {
      const reason = window.prompt('Why is this paper incorrect? (wrong subject/year, duplicate, unauthorized…)');
      if (reason && reason.trim()) {
        try {
          await api(`/api/question-bank/papers/${report.dataset.qbReport}/report`, {
            method: 'POST', body: JSON.stringify({ reason: reason.trim() })
          });
          toast('Thank you — admin will review this paper.');
        } catch (error) { toast(error.message); }
      }
    }
    const resolve = event.target.closest('[data-qb-resolve-report]');
    if (resolve) {
      try {
        await api(`/api/question-bank/admin/reports/${resolve.dataset.qbResolveReport}/resolve`, { method: 'PUT' });
        toast('Report resolved'); await loadQbAdmin();
      } catch (error) { toast(error.message); }
    }
    const view = event.target.closest('[data-qb-view]');
    if (view) qbOpenFile(view.dataset.qbView, false);
    const card = event.target.closest('[data-qb-card]');
    if (card && !event.target.closest('button, a')) qbOpenFile(card.dataset.qbCard, false);
    const download = event.target.closest('[data-qb-download]');
    if (download) qbOpenFile(download.dataset.qbDownload, true);
    const answer = event.target.closest('[data-qb-answer]');
    if (answer) {
      const box = $(`qb-answer-${answer.dataset.qbAnswer}`);
      if (box) {
        box.hidden = !box.hidden;
        answer.textContent = box.hidden ? 'Show answer' : 'Hide answer';
      }
    }
    const delPaper = event.target.closest('[data-qb-delete-paper]');
    if (delPaper) {
      try {
        await api(`/api/question-bank/papers/${delPaper.dataset.qbDeletePaper}`, { method: 'DELETE' });
        toast('Paper deleted'); await loadQbMine();
      } catch (error) { toast(error.message); }
    }
    const delQ = event.target.closest('[data-qb-delete-question]');
    if (delQ) {
      try {
        await api(`/api/question-bank/questions/${delQ.dataset.qbDeleteQuestion}`, { method: 'DELETE' });
        toast('Question deleted'); await loadQbMine();
      } catch (error) { toast(error.message); }
    }
    const mod = [
      ['[data-qb-approve-paper]', 'papers', 'approve'], ['[data-qb-reject-paper]', 'papers', 'reject'],
      ['[data-qb-approve-question]', 'questions', 'approve'], ['[data-qb-reject-question]', 'questions', 'reject']
    ];
    for (const [selector, kind, action] of mod) {
      const btn = event.target.closest(selector);
      if (btn) {
        const id = btn.dataset.qbApprovePaper || btn.dataset.qbRejectPaper
          || btn.dataset.qbApproveQuestion || btn.dataset.qbRejectQuestion;
        try {
          await api(`/api/question-bank/admin/${kind}/${id}`, {
            method: 'PUT', body: JSON.stringify({ action })
          });
          toast(action === 'approve' ? 'Approved' : 'Rejected');
          await loadQbAdmin();
        } catch (error) { toast(error.message); }
      }
    }
  });
}

/* ================= Start ================= */

async function start() {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('/sw.js').catch(() => {});
  }
  bindEvents();
  bindQuestionBank();
  bindGenerator();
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
    switchView(landingView());
  } catch {
    clearSession();
    showAuth();
  }
}

start();
