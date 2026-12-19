#!/bin/sh
# PR이 작업 흐름 규칙(개발 규칙 9장)을 지키는지 확인한다.
# 쓰는 법: PR_BRANCH=... PR_TITLE=... PR_BODY=... PR_AUTHOR=... scripts/check-pr.sh
# CI(.github/workflows/pr-rules.yml)가 부르고, 손으로 돌려도 된다.
set -u
: "${PR_BRANCH:?PR_BRANCH(브랜치 이름)가 필요합니다}"
: "${PR_TITLE:?PR_TITLE(PR 제목)이 필요합니다}"
PR_BODY=${PR_BODY:-}

TYPES='feat|fix|refactor|test|docs|build|ci|chore'
TASKS=docs/04-tasks.md

if [ "${PR_AUTHOR:-}" = "dependabot[bot]" ]; then
  echo "Dependabot PR은 확인하지 않습니다."
  exit 0
fi

fail=0
bad() {
  echo "✗ $1" >&2
  fail=1
}

# 브랜치: 종류/t번호-영어-설명
if printf '%s' "$PR_BRANCH" | grep -Eq "^($TYPES)/t[0-9]+-[a-z0-9]+(-[a-z0-9]+)*$"; then
  num=$(printf '%s' "$PR_BRANCH" | sed -E 's|^[a-z]+/t([0-9]+)-.*|\1|')
  task=$(printf 'T-%02d' "$(printf '%s' "$num" | sed 's/^0*//')")
  echo "✓ 브랜치 $PR_BRANCH ($task)"
else
  bad "브랜치 이름이 '종류/t번호-영어-설명'이 아닙니다: $PR_BRANCH (예: feat/t21-create-session)"
  task=""
fi

# 제목: 종류: 한국어 한 줄, 마침표 없음, T-번호 없음
if ! printf '%s' "$PR_TITLE" | grep -Eq "^($TYPES): .+"; then
  bad "PR 제목이 '종류: 설명' 형식이 아닙니다: $PR_TITLE (예: feat: 세션 만들기)"
elif printf '%s' "$PR_TITLE" | grep -Eq '\.$'; then
  bad "PR 제목 끝에 마침표를 찍지 않습니다: $PR_TITLE"
elif printf '%s' "$PR_TITLE" | grep -Eq 'T-[0-9]+'; then
  bad "PR 제목에 T-번호를 넣지 않습니다: $PR_TITLE"
else
  echo "✓ 제목 $PR_TITLE"
fi

# 본문: Closes #이슈번호
# HTML 주석(양식의 안내문) 안의 글자는 세지 않는다. GitHub처럼 대소문자는 가리지 않는다.
body=$(printf '%s' "$PR_BODY" | perl -0pe 's/<!--.*?-->//gs')
if printf '%s' "$body" | grep -Eiq '(^|[^A-Za-z])closes #[0-9]+'; then
  echo "✓ 본문에 Closes #번호"
else
  bad "본문에 'Closes #이슈번호'가 없습니다."
fi

# 작업 목록: 이 작업 줄이 있고 완료 칸에 ✅
if [ -n "$task" ]; then
  line=$(grep -E "^\| $task \|" "$TASKS" || true)
  if [ -z "$line" ]; then
    bad "$TASKS에 $task 줄이 없습니다."
  elif printf '%s' "$line" | grep -Eq '✅ *\| *$'; then
    echo "✓ $TASKS의 $task에 ✅"
  else
    bad "$TASKS의 $task \"완료\" 칸에 ✅가 없습니다."
  fi
fi

if [ "$fail" -ne 0 ]; then
  echo "작업 흐름 규칙은 docs/05-conventions.md 9장에 있습니다." >&2
  exit 1
fi
