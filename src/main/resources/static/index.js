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

// 두 말풍선 캐릭터. 주황은 아웅이, 초록은 다웅이입니다. 이용자에게 말을 거는 의견 보내기와 진행 단계에서는 웃습니다.
// 눈웃음은 진행 단계의 "함께 보기"에만, 삐진 얼굴은 부딪힌 일을 적은 사용 방법의 예시에만 씁니다.
const BUBBLE_A = '<path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#E8785A"/>';
const BUBBLE_B = '<path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#2F8F83" stroke="#fbf3ec" stroke-width="2.5" paint-order="stroke"/>';
const CHEEKS = '<ellipse cx="12" cy="18" rx="2.6" ry="1.6" fill="#fff" opacity=".38"/><ellipse cx="34" cy="18" rx="2.6" ry="1.6" fill="#fff" opacity=".38"/>';
const SMILE = '<path d="M19.5 18q3.5 3.6 7 0" fill="none" stroke="#3a2a2e" stroke-width="1.9" stroke-linecap="round"/>' + CHEEKS;
const FACE = '<ellipse class="eye" cx="17" cy="13" rx="2.1" ry="2.7" fill="#3a2a2e"/><ellipse class="eye" cx="29" cy="13" rx="2.1" ry="2.7" fill="#3a2a2e"/>' + SMILE;
const FACE_HAPPY = '<path d="M13.8 14.2q3.2-4.4 6.4 0M25.8 14.2q3.2-4.4 6.4 0" fill="none" stroke="#3a2a2e" stroke-width="2" stroke-linecap="round"/>' + SMILE;
const FACE_SULKY = '<ellipse cx="17" cy="13.4" rx="2.1" ry="2.5" fill="#3a2a2e"/><ellipse cx="29" cy="13.4" rx="2.1" ry="2.5" fill="#3a2a2e"/><path d="M13.6 10.2h6.8M25.6 10.2h6.8" fill="none" stroke="#3a2a2e" stroke-width="2" stroke-linecap="round"/><path d="M20.5 20q2.5 -2.2 5 0" fill="none" stroke="#3a2a2e" stroke-width="1.9" stroke-linecap="round"/>' + CHEEKS;

// 고정된 아이콘 마크업. 사용자 입력은 여기에 들어가지 않습니다.
const ICON = {
  logo: '<svg aria-hidden="true" viewBox="0 0 72 60"><path d="M8 6h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V14a8 8 0 0 1 8-8z" fill="#E8785A"/><path d="M34 16h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H34a8 8 0 0 1-8-8V24a8 8 0 0 1 8-8z" fill="#2F8F83"/><clipPath id="lgc"><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z"/></clipPath><path d="M24 14L48 14L24 40z" fill="#E8785A" clip-path="url(#lgc)"/><path d="M34 16h4a8 8 0 0 1 8 8v6a8 8 0 0 1-8 8H26V24a8 8 0 0 1 8-8z" fill="none" stroke="#FFFFFF" stroke-width="3" stroke-linejoin="round"/></svg>',
  bubbleA: '<svg viewBox="0 0 46 46" aria-hidden="true"><path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8H20l-9 8v-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#E8785A"/></svg>',
  bubbleB: '<svg viewBox="0 0 46 46" aria-hidden="true"><path d="M8 0h30a8 8 0 0 1 8 8v16a8 8 0 0 1-8 8h-3v8l-9-8H8a8 8 0 0 1-8-8V8a8 8 0 0 1 8-8z" fill="#2F8F83"/></svg>',
  lock: '<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="#4A2A3A" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>',
  pair: '<svg class="pair" viewBox="-2 -4 92 58" aria-hidden="true"><g class="nod-a">' + BUBBLE_A + FACE + '</g><g transform="translate(42 10)"><g class="nod-b">' + BUBBLE_B + FACE + "</g></g></svg>",
  stepA: '<svg viewBox="-2 -2 50 46" aria-hidden="true">' + BUBBLE_A + FACE + "</svg>",
  stepB: '<svg viewBox="-2 -2 50 46" aria-hidden="true">' + BUBBLE_B + FACE + "</svg>",
  stepBoth: '<svg viewBox="-2 -4 92 58" aria-hidden="true">' + BUBBLE_A + FACE_HAPPY + '<g transform="translate(42 10)">' + BUBBLE_B + FACE_HAPPY + "</g></svg>",
  sulkyA: '<svg viewBox="-2 -2 50 46" aria-hidden="true">' + BUBBLE_A + FACE_SULKY + "</svg>",
  sulkyB: '<svg viewBox="-2 -2 50 46" aria-hidden="true">' + BUBBLE_B + FACE_SULKY + "</svg>",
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

/* ---------- 작성 폼 (두 사람이 같이 씀) ---------- */
// A와 B는 별칭을 비웠을 때의 이름으로만 화면에 나옵니다 (R-03).
function writeForm({ intro, submitLabel, onSubmit, side }) {
  const slot = side === "b" ? "B" : "A";
  const head = el("b", {}, "내 이야기");
  const name = el("input", { type: "text", id: "name", maxlength: NAME_MAX, "aria-label": "별칭 (선택)", placeholder: "비우면 " + slot + "로 표시돼요", autocomplete: "off" });
  name.addEventListener("input", () => (head.textContent = (name.value.trim() || "내") + " 이야기"));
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
// now: 지금 차례(1~3). 누가 보든 같은 글자가 나옵니다. 지금 차례의 캐릭터만 둥실거립니다.
// failed: 답을 만들지 못했으면 마지막 단계를 아직 안 한 것으로 보여 줍니다 (S-07).
const STEPS = [["stepA", "먼저 쓰기"], ["stepB", "이어 쓰기"], ["stepBoth", "함께 보기"]];
function stepsBar(now, failed = false) {
  return el("div", { class: "steps" }, STEPS.map(([name, label], i) => {
    const n = i + 1;
    const state = n < now ? "done" : n === now && !failed ? "now" : "todo";
    const note = state === "done" ? " (완료)" : state === "now" ? " (지금)" : "";
    return el("div", { class: state, role: "img", "aria-label": n + "단계 " + label + note },
      el("span", { class: "buddy" }, icon(name), state === "done" ? checkMark() : null), el("b", {}, label));
  }));
}
// 소개를 먼저 읽고, "이제 이야기를 써볼까요?"부터 글쓰기가 시작됩니다.
const introHead = (now) => [
  el("h1", {}, el("span", { class: "a" }, "서로 더 "), el("span", { class: "b" }, "지치기 전에")),
  // AI가 답한다는 것을 쓰기 전에 알리는 문장입니다 (P-4).
  el("p", { class: "lead intro" }, "대화할수록 제자리라면 각자 따로 적어보세요. ", el("br"), el("b", {}, "AI가 서로의 입장을 헤아리고 타협점을 제안해줘요.")),
  el("ul", { class: "promise" },
    el("li", {}, "로그인 없이 결과까지 무료로 봐요"),
    el("li", {}, "한 사람씩 자기 이야기를 적어요"),
    el("li", {}, "AI가 두 사람의 마음을 각각 헤아려줘요"),
    el("li", {}, "누가 옳은지 따지지 않아요"),
    el("li", {}, "쓴 글은 상대방에게 보이지 않아요")),
  el("div", { class: "howto-row" }, el("button", { type: "button", class: "howto", onclick: () => openGuide() }, "사용 방법 보기")),
  el("h2", { class: "start" }, "이제 이야기를 써볼까요?"),
  stepsBar(now),
  el("div", { class: "tips" },
    el("b", {}, "이렇게 써주면 좋아요"),
    el("ol", {},
      el("li", {}, "무슨 일이 있었는지"),
      el("li", {}, "내 마음이나 생각은 어땠는지"),
      el("li", {}, "상대방에게 무엇을 바랐는지"))),
];

/* ---------- 사용 방법 (작은 그림으로 흐름 보여주기) ---------- */
// 그림 속 글은 예시입니다. 실제 사용자 글이 아닙니다.
const gmWrite = (key, name, text) => el("div", { class: "gm-card " + key },
  el("div", { class: "gm-head" }, icon(key === "a" ? "sulkyA" : "sulkyB"), name + " 이야기"),
  el("div", { class: "gm-text" }, text));
const gmHeart = (key, name, text) => el("div", { class: "gm-heart " + key },
  el("div", { class: "gm-who" }, el("i", {}, name)), text);
const GUIDE_STEPS = [
  { title: "한 사람이 먼저 이야기를 적어요", desc: "별칭은 비워도 돼요.", strong: "쓴 글은 상대방에게 보이지 않아요.",
    art: () => gmWrite("a", "아웅이", "다웅이랑 연락 문제로 자꾸 부딪혀요. 답장이 몇 시간씩 없으면 저한테 관심이 없는 것 같아 서운해요.") },
  { title: "상대방에게 링크를 보내요", desc: "같은 기기에서 이어서 쓸 수도 있어요.",
    art: () => [
      el("div", { class: "gm-card" },
        el("div", { class: "gm-title" }, "상대방에게 링크 전달하기"),
        el("div", { class: "gm-link" }, el("span", {}, "https://guna.kr/..."), el("span", {}, "링크 복사"))),
      el("div", { class: "gm-wide" }, "여기서 작성하기"),
    ] },
  { title: "상대방도 자기 이야기를 적어요", desc: "다 쓰면 결과를 만들기 시작해요.",
    art: () => gmWrite("b", "다웅이", "아웅이랑 연락 문제로 자꾸 부딪혀요. 일할 때는 휴대폰을 잘 못 보는데, 답이 늦다고 서운해해서 부담스러워요.") },
  { title: "AI가 두 사람의 마음을 헤아려줘요", desc: "두 사람에게 제안도 해줘요. 누가 옳은지 따지지 않아요.",
    art: () => [
      el("div", { class: "gm-label" }, "각자의 마음"),
      gmHeart("a", "아웅이", "아웅이는 답장 횟수보다, 다웅이가 나를 생각하고 있다는 걸 느끼고 싶었을 것 같아요."),
      gmHeart("b", "다웅이", "다웅이는 마음이 식은 게 아니라, 일하느라 답할 틈이 없어 난감했을 것 같아요."),
      el("div", { class: "gm-label" }, "이렇게 해보면 어때요?"),
      el("div", { class: "gm-card" }, "다웅이는 바쁠 때 “이따 연락할게” 한마디만 남기고, 아웅이는 일이 끝날 때까지 기다려주면 어떨까요?"),
    ] },
];
// 개인정보 처리방침 팝업: /privacy 페이지를 그대로 창 안에 보여줍니다.
let policyDialog = null;
function openPolicy() {
  if (!policyDialog) {
    policyDialog = el("dialog", { class: "guide policy", "aria-label": "개인정보 처리방침", tabindex: "-1" },
      el("div", { class: "guide-head" },
        el("b", {}, "개인정보 처리방침"),
        el("button", { type: "button", onclick: () => policyDialog.close() }, "닫기")),
      el("iframe", { src: "/privacy", title: "개인정보 처리방침" }));
    policyDialog.addEventListener("click", (e) => { if (e.target === policyDialog) policyDialog.close(); });
    document.body.append(policyDialog);
  }
  policyDialog.showModal();
  policyDialog.focus(); // 닫기 버튼 대신 창에 초점을 둬 휴대폰에서 버튼 테두리가 보이지 않게 합니다.
}

let guideDialog = null;
function openGuide() {
  if (!guideDialog) {
    guideDialog = el("dialog", { class: "guide", "aria-label": "사용 방법", tabindex: "-1" },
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
  guideDialog.focus(); // 닫기 버튼 대신 창에 초점을 둬 휴대폰에서 버튼 테두리가 보이지 않게 합니다.
  guideDialog.scrollTop = 0;
}

/* ---------- 의견 보내기 (S-12) ---------- */
const OPINION_MAX = 500;

let opinionDialog = null;
function openOpinion() {
  if (!opinionDialog) {
    const body = el("div", { class: "opinion-body" }, opinionForm(() => {
      body.replaceChildren(icon("pair"), el("p", { role: "status" }, "고마워요, 잘 읽어볼게요"),
        el("button", { type: "button", onclick: () => opinionDialog.close() }, "닫기"));
      opinionDialog.focus(); // 누른 버튼이 사라지므로 초점을 창으로 옮깁니다.
      sent = true;
    }));
    let sent = false;
    opinionDialog = el("dialog", { class: "guide opinion", "aria-label": "의견 보내기", tabindex: "-1" },
      el("div", { class: "guide-head" },
        el("b", {}, "의견 보내기"),
        el("button", { type: "button", onclick: () => opinionDialog.close() }, "닫기")),
      body);
    // 바깥을 눌러야 닫힙니다. 글을 끌어 선택하다 바깥에서 손을 떼면 닫지 않습니다.
    let pressedOutside = false;
    opinionDialog.addEventListener("pointerdown", (e) => { pressedOutside = e.target === opinionDialog; });
    opinionDialog.addEventListener("click", (e) => { if (pressedOutside && e.target === opinionDialog) opinionDialog.close(); });
    // 보낸 뒤에 닫으면 다음에는 빈 창으로 엽니다. 보내기 전에 닫으면 쓰던 글을 그대로 둡니다.
    opinionDialog.addEventListener("close", () => { if (sent) { opinionDialog.remove(); opinionDialog = null; } });
    document.body.append(opinionDialog);
  }
  opinionDialog.showModal();
  opinionDialog.focus(); // 닫기 버튼 대신 창에 초점을 둬 휴대폰에서 버튼 테두리가 보이지 않게 합니다.
}

function opinionForm(onSent) {
  const text = el("textarea", { "aria-label": "의견", maxlength: OPINION_MAX, placeholder: "좋았던 점, 아쉬웠던 점을 적어주세요." });
  const count = el("div", { class: "count" }, "0 / " + OPINION_MAX);
  const error = el("div", { class: "error", role: "alert" });
  const send = el("button", { class: "primary", type: "submit", disabled: true }, "보내기");
  text.addEventListener("input", () => {
    const n = text.value.trim().length;
    count.textContent = n + " / " + OPINION_MAX;
    send.disabled = n < 1;
  });
  return el("form", { onsubmit: async (e) => {
      e.preventDefault();
      error.textContent = "";
      send.disabled = true;
      text.readOnly = true;
      try { await api("POST", "/api/opinions", { text: text.value.trim() }); }
      catch (err) { error.textContent = err.message; send.disabled = false; text.readOnly = false; return; }
      onSent();
    } },
    icon("pair"), text, count, error, send,
    el("small", {}, "답장이 필요하면 ", el("a", { href: "mailto:contact@guna.kr" }, "contact@guna.kr")));
}

// 모든 화면에 떠 있는 캐릭터. 화면을 다시 그려도 남도록 #app 밖에 둡니다.
document.body.append(el("button", { type: "button", class: "opinion-open", "aria-label": "의견 보내기", onclick: openOpinion },
  icon("pair"), el("span", {}, "의견 보내기")));

// 관계 고르기 (S-01, R-07). 하나만 고르고, 다시 누르면 풀린다. 고른 값은 통계에만 쓰고 AI에게 넘기지 않는다 (R-24).
const RELATIONS = [["couple", "연인·부부"], ["family", "가족"], ["friend", "친구"], ["acquaintance", "지인"]];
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
    intro: [introHead(1), relation.node],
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
  const input = el("input", { type: "text", readonly: true, value: link, "aria-label": "상대방에게 보낼 링크" });
  const copy = copyButton("링크 복사", link);
  show(
    el("h1", {}, "상대방 이야기도 들어볼게요"),
    el("p", { class: "lead" }, "상대방이 다 쓰면 결과창으로 이동해요."),
    stepsBar(2),
    el("div", { class: "card" },
      el("div", { class: "opt-title mb-10" }, "상대방에게 링크 전달하기"),
      el("div", { class: "linkbox" }, input, copy),
      // 기한 안내 (R-40, D-12)
      el("p", { class: "foot foot-left" }, "3일 안에 상대방이 쓰지 않으면 지워져요.")),
    el("button", { type: "button", class: "wide", onclick: () => { forceWriteAsB = true; renderPartnerForm(s); } }, "여기서 작성하기"),
    el("p", { class: "foot" }, el("span", { class: "dots" }, el("i"), el("i"), el("i")), el("br"), "상대방의 글을 기다리는 중이에요"));
}

// 먼저 쓴 사람이 다른 브라우저에서 링크를 열면 역할 기록이 없어 이 화면이 나옵니다 (R-32).
// 글이 사라진 줄 알고 또 쓰지 않게 맨 위에서 알려 줍니다.
const firstWrittenNote = () => el("div", { class: "written" },
  el("b", {}, "한 사람이 먼저 적었어요"),
  "이제 다른 한 사람이 적을 차례예요. 이미 썼다면 나중에 이 링크를 다시 열어주세요.");

function renderPartnerForm(s) {
  stopPolling();
  show(writeForm({
    side: "b",
    intro: forceWriteAsB
      ? [el("h1", {}, "이어서 이야기를 적어주세요"), stepsBar(2)]
      : [firstWrittenNote(), introHead(2)],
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
    el("h1", {}, "두 사람의 글을 읽고 있어요"),
    el("p", { class: "lead" }, "보통 30초 내외로 결과가 나와요. 조금만 기다려주세요."),
    stepsBar(3),
    el("p", { class: "foot" }, el("span", { class: "dots" }, el("i"), el("i"), el("i"))));
}

function renderError(s) {
  const btn = el("button", { class: "primary", type: "button", onclick: async () => {
    btn.disabled = true;
    await api("POST", "/api/sessions/" + s.id + "/retry").catch(() => {});
    load();
  } }, "다시 시도하기");
  show(el("h1", {}, "해석을 만들지 못했어요"), el("p", { class: "lead" }, s.error || "잠시 뒤 다시 시도해주세요. 두 사람의 글은 그대로 있어요."), stepsBar(3, true), btn);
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
          el("li", {}, "내 마음이나 생각은 어땠는지"),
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
