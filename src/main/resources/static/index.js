const TEXT_MIN = 1, TEXT_MAX = 2000;
const app = document.getElementById("app");
document.getElementById("policy-link").addEventListener("click", (e) => { e.preventDefault(); openPolicy(); });
const sessionId = (location.pathname.match(/^\/s\/([\w-]+)/) || [])[1] || null;
let pollTimer = null;
let forceWriteAsB = false;
let shown = null; // 지금 그려 둔 화면. 같은 화면은 다시 그리지 않으므로, 화면을 그릴 때마다 꼭 바꿉니다.
const NAME_MAX = 8;
// 받침 유무에 따라 조사를 고릅니다. 예: josa("달님", "이", "가") → "달님이"
function josa(word, withBatchim, without) {
  const code = word.charCodeAt(word.length - 1);
  const has = code >= 0xac00 && code <= 0xd7a3 ? (code - 0xac00) % 28 !== 0 : false;
  return word + (has ? withBatchim : without);
}

// 고정된 아이콘 마크업. 사용자 입력은 여기에 들어가지 않습니다.
const ICON = {
  logo: '<svg aria-hidden="true" viewBox="0 0 72 60"><path d="M8 6h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V14a8 8 0 0 1 8-8z" fill="#E8785A"/><path d="M34 16h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H34a8 8 0 0 1-8-8V24a8 8 0 0 1 8-8z" fill="#2F8F83"/><clipPath id="lgc"><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z"/></clipPath><path d="M24 14L48 14L24 40z" fill="#E8785A" clip-path="url(#lgc)"/><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z" fill="none" stroke="#FFFFFF" stroke-width="3" stroke-linejoin="round"/></svg>',
  overlap: '<svg aria-hidden="true" viewBox="0 0 72 60"><path d="M8 6h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V14a8 8 0 0 1 8-8z" fill="#E8785A"/><path d="M34 16h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H34a8 8 0 0 1-8-8V24a8 8 0 0 1 8-8z" fill="#2F8F83"/><clipPath id="lgc"><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z"/></clipPath><path d="M24 14L48 14L24 40z" fill="#E8785A" clip-path="url(#lgc)"/><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z" fill="none" stroke="#FFFFFF" stroke-width="3" stroke-linejoin="round"/></svg>',
  bubbleA: '<svg viewBox="0 0 46 46" aria-hidden="true"><path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#E8785A"/></svg>',
  bubbleB: '<svg viewBox="0 0 46 46" aria-hidden="true"><path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#2F8F83"/></svg>',
  cross: '<svg viewBox="0 0 44 36" aria-hidden="true"><path d="M4 6C18 6 18 30 40 30" fill="none" stroke="#E8785A" stroke-width="6" stroke-linecap="round"/><path d="M4 30C18 30 18 6 40 6" fill="none" stroke="#2F8F83" stroke-width="6" stroke-linecap="round"/></svg>',
  lock: '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="#4A2A3A" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>',
};
function icon(name) {
  const t = document.createElement("template");
  t.innerHTML = ICON[name];
  return t.content.firstChild;
}
document.getElementById("logo").replaceWith(icon("logo"));

// 작은 DOM 헬퍼. 사용자 입력과 모델 출력은 항상 텍스트 노드로만 넣습니다.
function el(tag, attrs, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (k === "class") node.className = v;
    else if (k.startsWith("on")) node.addEventListener(k.slice(2), v);
    else if (v !== false && v != null) node.setAttribute(k, v === true ? "" : v);
  }
  for (const c of children.flat(Infinity)) {
    if (c == null || c === false) continue;
    node.append(c.nodeType ? c : document.createTextNode(String(c)));
  }
  return node;
}
function show(...nodes) { app.replaceChildren(...nodes.flat(Infinity).filter(Boolean)); window.scrollTo(0, 0); }

// 서버가 문구를 주지 않을 때(연결 끊김, 서버 앞단의 오류 페이지 등) 화면이 채우는 문구 (명세서 1.7)
const CONNECTION_DETAIL = "연결이 원활하지 않아요. 잠시 뒤 다시 시도해주세요.";

async function api(method, url, body) {
  let res;
  try {
    res = await fetch(url, {
      method,
      headers: body ? { "Content-Type": "application/json" } : undefined,
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new Error(CONNECTION_DETAIL);
  }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.detail || CONNECTION_DETAIL);
  return data;
}

// 복사 버튼: 누르면 잠깐 "복사됐어요"로 바뀝니다. 두 글자를 같은 자리에 겹쳐 두어 버튼 크기는 그대로입니다.
function copyButton(label, text) {
  const idle = el("span", {}, label);
  const done = el("span", { class: "off" }, "복사됐어요");
  const btn = el("button", { type: "button", class: "swap", onclick: async () => {
    try { await navigator.clipboard.writeText(text); }
    catch {
      const box = el("textarea", { class: "copy-box" }, text);
      document.body.append(box); box.select(); document.execCommand("copy"); box.remove();
    }
    idle.className = "off"; done.className = "";
    setTimeout(() => { idle.className = ""; done.className = "off"; }, 1600);
  } }, idle, done);
  return btn;
}

const roleKey = (id) => "grg:role:" + id;
const getRole = (id) => localStorage.getItem(roleKey(id));
const setRole = (id, role) => localStorage.setItem(roleKey(id), role);

/* ---------- 작성 폼 (A와 B가 같이 씀) ---------- */
function writeForm({ intro, submitLabel, onSubmit, side }) {
  const slot = side === "b" ? "B" : "A";
  const head = el("b", {}, slot + " 이야기");
  const name = el("input", { type: "text", id: "name", maxlength: NAME_MAX, "aria-label": "별칭 (선택)", placeholder: "비우면 " + slot + "로 표시돼요", autocomplete: "off" });
  name.addEventListener("input", () => (head.textContent = (name.value.trim() || slot) + " 이야기"));
  const text = el("textarea", { id: "text", "aria-label": "이야기", maxlength: TEXT_MAX, placeholder: "무슨 일이 있었나요?" });
  const count = el("span", {}, "0 / " + TEXT_MAX);
  const need = el("span", {});
  const error = el("div", { class: "error", role: "alert" });
  const submit = el("button", { class: "primary", type: "submit", disabled: true }, submitLabel);

  function refresh() {
    const n = text.value.trim().length;
    count.textContent = n + " / " + TEXT_MAX;
    submit.disabled = n < TEXT_MIN;
  }
  text.addEventListener("input", refresh);

  const form = el("form", { class: "card" + (side === "b" ? " b" : ""), onsubmit: async (e) => {
      e.preventDefault();
      error.textContent = "";
      submit.disabled = true;
      try { await onSubmit({ text: text.value.trim(), name: name.value.trim() }); }
      catch (err) { error.textContent = err.message; submit.disabled = false; }
    } },
    el("div", { class: "formhead" }, icon(side === "b" ? "bubbleB" : "bubbleA"),
      head),
    el("label", { class: "namerow", for: "name" }, el("span", {}, "별칭 ", el("small", {}, "(선택)")), name),
    text,
    el("div", { class: "meta" }, need, count),
    el("div", { class: "notice" }, icon("lock"),
      el("span", {}, el("b", {}, "글은 상대방에게 보이지 않아요."))),
    error,
    submit);
  return [intro, form];
}

/* ---------- 진행 단계 ---------- */
function checkMark() {
  const span = el("span", { class: "check", "aria-hidden": "true" });
  span.innerHTML = '<svg viewBox="0 0 12 12" fill="none" stroke="#fff" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M2.5 6.3l2.4 2.4 4.6-5"/></svg>';
  return span;
}
// now: 지금 차례(1~3, 4면 모두 완료). 누가 보든 같은 글자가 나옵니다.
function stepsBar(now) {
  const labels = ["A 작성", "B 작성", "결과"];
  return el("div", { class: "steps" }, labels.map((label, i) => {
    const n = i + 1;
    const state = n < now ? "done" : n === now ? "now" : "todo";
    const note = state === "done" ? " (완료)" : state === "now" ? " (지금)" : "";
    return el("div", { class: state, "aria-label": n + "단계 " + label + note }, el("i", {}, String(n)), el("b", {}, label, state === "done" ? checkMark() : null));
  }));
}
const introHead = () => [
  el("h1", {}, el("span", { class: "a" }, "어디서 "), el("span", { class: "b" }, "엇갈렸는지")),
  el("ul", { class: "bullets" },
    el("li", {}, "AI가 갈등을 중립의 입장에서 풀어줘요."),
    el("li", {}, "누가 더 잘못했나 따지지 않아요.")),
  el("div", { class: "howto-row" }, el("button", { type: "button", class: "howto", onclick: () => openGuide() }, "사용 방법")),
  el("div", { class: "tips" },
    el("b", {}, "이렇게 써주면 좋아요"),
    el("ol", {},
      el("li", {}, "무슨 일이 있었는지"),
      el("li", {}, "그때 어떤 마음이었는지"),
      el("li", {}, "상대방에게 무엇을 바랐는지"))),
];

/* ---------- 사용 방법 (작은 그림으로 흐름 보여주기) ---------- */
// 그림 속 글은 예시입니다. 실제 사용자 글이 아닙니다.
const gmWrite = (key, name, text) => el("div", { class: "gm-card " + key },
  el("div", { class: "gm-head" }, icon(key === "a" ? "bubbleA" : "bubbleB"), name + " 이야기"),
  el("div", { class: "gm-text" }, text));
const gmHeart = (key, name, text) => el("div", { class: "gm-heart " + key },
  el("div", { class: "gm-who" }, el("i", {}, name)), text);
const GUIDE_STEPS = [
  { title: "A가 먼저 이야기를 적어요", desc: "별칭은 비워도 돼요.", strong: "적은 글은 상대방에게 보이지 않아요.",
    art: () => gmWrite("a", "민지", "1주년인데 준호가 당일 아침에 저녁 약속을 미뤘어요. 나만 이 날을 기다린 것 같았어요.") },
  { title: "B에게 링크를 보내요", desc: "같은 기기에서 이어서 쓸 수도 있어요.",
    art: () => el("div", { class: "gm-card" },
      el("div", { class: "gm-title" }, "B에게 링크 전달하기"),
      el("div", { class: "gm-link" }, el("span", {}, "B에게 보낼 링크"), el("span", {}, "링크 복사"))) },
  { title: "B도 자기 이야기를 적어요", desc: "다 쓰면 결과를 만들기 시작해요.",
    art: () => gmWrite("b", "준호", "1주년 날 아침에 갑자기 회사 일이 터져서 저녁 약속을 미뤘어요. 미안하다고 했는데 민지가 계속 말을 안 해요.") },
  { title: "각자의 마음을 헤아리고, 두 사람에게 제안을 해줘요", desc: "누가 옳은지는 말하지 않아요.",
    art: () => [
      el("div", { class: "gm-label" }, "각자의 마음"),
      gmHeart("a", "민지", "민지는 그날을 많이 기다렸던 만큼, 사과를 들었어도 실망하고 서운한 마음이 컸을 것 같아요."),
      gmHeart("b", "준호", "준호도 미루고 싶어서 미룬 게 아니라 어쩔 수 없었던 거라, 기대했던 만큼 아쉬웠을 것 같아요."),
      el("div", { class: "gm-label" }, "이렇게 해보면 어때요?"),
      el("div", { class: "gm-card" }, "준호는 민지를 조금 더 보듬어 주고, 민지는 어떤 마음이었는지 말해 주면 좋을 것 같아요."),
    ] },
];
// 개인정보 처리방침 팝업: /privacy 페이지를 그대로 창 안에 보여줍니다.
let policyDialog = null;
function openPolicy() {
  if (!policyDialog) {
    policyDialog = el("dialog", { class: "guide policy", "aria-label": "개인정보 처리방침" },
      el("div", { class: "guide-head" },
        el("b", {}, "개인정보 처리방침"),
        el("button", { type: "button", onclick: () => policyDialog.close() }, "닫기")),
      el("iframe", { src: "/privacy", title: "개인정보 처리방침" }));
    policyDialog.addEventListener("click", (e) => { if (e.target === policyDialog) policyDialog.close(); });
    document.body.append(policyDialog);
  }
  policyDialog.showModal();
}

let guideDialog = null;
function openGuide() {
  if (!guideDialog) {
    guideDialog = el("dialog", { class: "guide", "aria-label": "사용 방법" },
      el("div", { class: "guide-head" },
        el("b", {}, "이렇게 진행돼요"),
        el("button", { type: "button", onclick: () => guideDialog.close() }, "닫기")),
      el("div", { class: "guide-body" }, GUIDE_STEPS.map((step, i) =>
        el("div", { class: "gstep" },
          el("b", {}, el("i", {}, String(i + 1)), step.title),
          el("p", {}, step.desc, step.strong && [" ", el("b", {}, step.strong)]),
          el("div", { class: "gm", role: "img", "aria-label": (i + 1) + "단계 예시 그림: " + step.title }, step.art())))));
    // 바깥 어두운 부분을 누르면 닫힙니다.
    guideDialog.addEventListener("click", (e) => { if (e.target === guideDialog) guideDialog.close(); });
    document.body.append(guideDialog);
  }
  guideDialog.showModal();
  guideDialog.scrollTop = 0;
}

// 관계 고르기 (S-01, R-07). 하나만 고르고, 다시 누르면 풀린다. 고른 값은 통계에만 쓰고 AI에게도 넘기지 않는다 (R-24).
const RELATIONS = [["couple", "연인·부부"], ["family", "가족"], ["friend", "친구"], ["coworker", "직장 동료"], ["other", "그 외"]];
function relationPicker() {
  let chosen = null;
  const buttons = RELATIONS.map(([value, label]) => el("button", { type: "button", "aria-pressed": "false", onclick: () => {
    chosen = chosen === value ? null : value;
    buttons.forEach((b, i) => b.setAttribute("aria-pressed", String(RELATIONS[i][0] === chosen)));
  } }, label));
  const node = el("div", { class: "relation", role: "group", "aria-labelledby": "relation-title" },
    el("b", { id: "relation-title" }, "어떤 사이인가요? ", el("small", {}, "(선택)")),
    el("div", { class: "chips" }, buttons));
  return { node, value: () => chosen };
}

/* ---------- 화면들 ---------- */
function renderHome() {
  const relation = relationPicker();
  show(writeForm({
    intro: [stepsBar(1), introHead(), relation.node],
    submitLabel: "다 썼어요",
    onSubmit: async (body) => {
      const { id } = await api("POST", "/api/sessions", { ...body, relation: relation.value() });
      setRole(id, "a");
      location.href = "/s/" + id;
    },
  }));
}

function renderWaiting(s) {
  const link = location.origin + "/s/" + s.id;
  const input = el("input", { type: "text", readonly: true, value: link, "aria-label": "B에게 보낼 링크" });
  const copy = copyButton("링크 복사", link);
  show(
    stepsBar(2),
    el("h1", {}, "B의 이야기도 들어볼게요"),
    el("p", { class: "lead" }, "B가 다 쓰면 결과창으로 이동해요."),
    el("div", { class: "card" },
      el("div", { class: "opt-title mb-10" }, "B에게 링크 전달하기"),
      el("div", { class: "linkbox" }, input, copy),
      // 기한 안내 (R-40, D-12)
      el("p", { class: "foot foot-left" }, "3일 안에 B가 쓰지 않으면 지워져요.")),
    el("button", { type: "button", class: "wide", onclick: () => { forceWriteAsB = true; renderPartnerForm(s); } }, "여기서 작성하기"),
    el("p", { class: "foot" }, el("span", { class: "dots" }, el("i"), el("i"), el("i")), el("br"), "B의 글을 기다리는 중이에요"));
}

function renderPartnerForm(s) {
  stopPolling();
  show(writeForm({
    side: "b",
    // 같은 기기에서 이어 쓸 때는 먼저 쓴 사람 기준으로, 링크로 온 사람에게는 그 사람 기준으로 단계를 보여줍니다.
    intro: forceWriteAsB
      ? [stepsBar(2), el("h1", {}, "B의 이야기를 적어주세요")]
      : [stepsBar(2), introHead()],
    submitLabel: "결과 보기",
    onSubmit: async (body) => {
      await api("POST", "/api/sessions/" + s.id + "/b", body);
      // 같은 기기에서 이어 쓴 경우에는 두 사람이 같이 보는 것으로 봅니다.
      setRole(s.id, forceWriteAsB ? "both" : "b");
      forceWriteAsB = false;
      load();
    },
  }));
}

function renderGenerating(s) {
  show(
    stepsBar(3),
    el("h1", {}, "두 사람의 글을 읽고 있어요"),
    el("p", { class: "lead" }, "보통 30초 내외로 결과가 나와요. 조금만 기다려주세요."),
    el("p", { class: "foot" }, el("span", { class: "dots" }, el("i"), el("i"), el("i"))));
}

function renderError(s) {
  const btn = el("button", { class: "primary", type: "button", onclick: async () => {
    btn.disabled = true;
    await api("POST", "/api/sessions/" + s.id + "/retry").catch(() => {});
    load();
  } }, "다시 시도하기");
  show(stepsBar(3), el("h1", {}, "해석을 만들지 못했어요"), el("p", { class: "lead" }, s.error || "잠시 뒤 다시 시도해주세요. 두 사람의 글은 그대로 있어요."), btn);
}

function feedbackBlock(s, who) {
  const key = "grg:fb:" + s.id + ":" + who;
  const options = [["yes", "맞아요"], ["no", "달라요"]];
  const wrap = el("div", { class: "fbwrap " + who });
  const send = (answer, note) => api("POST", "/api/sessions/" + s.id + "/feedback", { who, answer, note }).catch(() => {});
  const thanks = () => { wrap.classList.remove("open"); wrap.replaceChildren(el("div", { class: "fbq", role: "status" }, "알려주셔서 고마워요.")); };
  // 다르다고 하면 어떤 점이 달랐는지 한 줄을 받습니다. 상대방에게는 보이지 않습니다.
  const askWhy = (answer) => {
    const note = el("textarea", { class: "short", maxlength: 300, "aria-label": "어떤 점이 달랐나요?", placeholder: "예: 화난 게 아니라 서운했던 거예요" });
    const submit = el("button", { type: "button", class: "primary", onclick: async () => {
      submit.disabled = true;
      await send(answer, note.value.trim());
      thanks();
    } }, "보내기");
    wrap.classList.add("open");
    wrap.replaceChildren(
      el("div", { class: "fbq" }, "어떤 점이 달랐나요?"),
      el("div", { class: "fbdone" }, "다른 사람에게 보이지 않아요."),
      note, submit);
    note.focus();
  };
  if (localStorage.getItem(key)) { thanks(); return wrap; }
  wrap.append(
    el("div", { class: "fbq" }, "내 마음과 맞나요?"),
    el("div", { class: "fb" }, options.map(([value, label]) =>
      el("button", { type: "button", onclick: () => {
        localStorage.setItem(key, value);
        send(value, "");
        if (value === "yes") thanks(); else askWhy(value);
      } }, label))));
  return wrap;
}

function renderResult(s) {
  const r = s.result;
  const mock = s.mock ? el("div", { class: "mock" }, "지금은 API 키 없이 실행 중이라 화면 확인용 예시 결과가 나와요.") : null;

  if (r.status === "insufficient") {
    show(
      // 이유가 무엇이든 항상 같은 화면을 보여줍니다. (모델이 준 message는 일부러 쓰지 않음)
      el("h1", {}, "조금 더 자세히 적어주세요"),
      el("p", { class: "lead" }, "적어주신 내용만으로는 서로의 입장을 정확히 헤아리기 어려워요."),
      el("div", { class: "card" },
        el("div", { class: "opt-title mb-8" }, "이렇게 적어보세요"),
        el("ul", { class: "bullets m-0" },
          el("li", {}, "무슨 일이 있었는지"),
          el("li", {}, "그때 어떤 마음이었는지"),
          el("li", {}, "상대방에게 무엇을 바랐는지"))),
      el("button", { class: "primary", type: "button", onclick: () => (location.href = "/") }, "다시 쓰기"));
    return;
  }

  const role = getRole(s.id);
  // 누가 보든 같은 이름(별칭, 없으면 A/B)으로 부릅니다.
  const label = (key) => (key === "a" ? s.aName : s.bName);
  const t = (text) => text;
  const person = (key) => el("div", { class: "heart " + key + (key === "a" ? " left" : " right") },
    el("div", { class: "who-row mb-10" },
      el("span", { class: "who mb-0 " + key }, label(key))),
    el("p", { class: "m-0" }, t(r[key].feeling)));
  // 해석이 맞는지는 그 사람 말풍선 바로 밑에서 묻습니다. 글을 쓴 기기에서만 나옵니다.
  const check = (key) => (role === key || role === "both" ? feedbackBlock(s, key) : null);

  const link = location.origin + "/s/" + s.id;
  const share = copyButton("결과 링크 복사", link);

  show(
    stepsBar(3),
    mock,
    el("h2", { class: "mt-0" }, "각자의 마음"),
    person("a"), check("a"),
    person("b"), check("b"),
    r.suggestion ? el("h2", {}, "이렇게 해보면 어때요?") : null,
    r.suggestion ? el("div", { class: "card" }, el("p", { class: "m-0" }, r.suggestion)) : null,

    el("div", { class: "actions" },
      el("button", { class: "primary", type: "button", onclick: () => (location.href = "/") }, "새 이야기 쓰기"),
      share),
    // 기한 안내 (R-48, D-12)
    el("p", { class: "foot" }, "AI가 쓴 해석이에요. 틀릴 수 있으니 참고만 해주세요.", el("br"), "이 링크는 7일 뒤 닫혀요."));
}

/* ---------- 상태에 따라 화면 고르기 ---------- */
function stopPolling() { clearTimeout(pollTimer); pollTimer = null; }

async function load() {
  stopPolling();
  let s;
  try { s = await api("GET", "/api/sessions/" + sessionId); }
  catch (err) {
    show(el("h1", {}, "페이지를 찾을 수 없어요"), el("p", { class: "lead" }, "주소가 맞는지 확인해주세요."),
      el("button", { class: "primary", type: "button", onclick: () => (location.href = "/") }, "새로 시작하기"));
    shown = "notFound";
    return;
  }
  if (s.state === "waiting") {
    if (forceWriteAsB) return; // 상대방이 이 기기에서 쓰는 중에는 화면을 바꾸지 않습니다.
    if (getRole(s.id) === "a") {
      // 같은 화면을 다시 그리면 버튼과 포커스가 초기화되므로 처음 한 번만 그립니다.
      if (shown !== "waiting") { renderWaiting(s); shown = "waiting"; }
      pollTimer = setTimeout(load, 3000);
    } else { renderPartnerForm(s); shown = "partner"; }
  } else if (s.state === "generating") {
    if (shown !== "generating") { renderGenerating(s); shown = "generating"; }
    pollTimer = setTimeout(load, 2000);
  } else if (s.state === "error") {
    renderError(s); shown = "error";
  } else {
    renderResult(s); shown = "result";
  }
}

if (sessionId) load(); else renderHome();
