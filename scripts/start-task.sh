#!/bin/sh
# 작업을 시작하기 전에 확인하고 브랜치를 만든다 (개발 규칙 9장).
# 쓰는 법: scripts/start-task.sh T-57 feat/t57-relation-select
# 확인은 모두 origin/main에서 하고, 다 통과해야 브랜치를 옮긴다. 로컬 main으로 옮기지 않는다.
# 이슈를 만드는 일은 하지 않는다. 열린 이슈가 있으면 번호를, 없으면 "없음"을 알린다.
set -eu

TYPES='feat|fix|refactor|test|docs|build|ci|chore'
TASKS=docs/04-tasks.md

if [ $# -ne 2 ]; then
  echo "쓰는 법: scripts/start-task.sh T-번호 종류/t번호-영어-설명" >&2
  exit 2
fi
branch=$2

if ! printf '%s' "$1" | grep -Eq '^T-[0-9]+$'; then
  echo "T-번호 형식이 아닙니다: $1 (예: T-57)" >&2
  exit 1
fi
if ! printf '%s' "$branch" | grep -Eq "^($TYPES)/t[0-9]+-[a-z0-9]+(-[a-z0-9]+)*$"; then
  echo "브랜치 이름이 '종류/t번호-영어-설명'이 아닙니다: $branch" >&2
  exit 1
fi
tnum=$(printf '%s' "$1" | sed -E 's|^T-0*([0-9]+)$|\1|')
bnum=$(printf '%s' "$branch" | sed -E 's|^[a-z]+/t0*([0-9]+)-.*|\1|')
if [ "$bnum" != "$tnum" ]; then
  echo "브랜치의 번호(t$bnum)가 작업 번호($1)와 다릅니다." >&2
  exit 1
fi
task=$(printf 'T-%02d' "$tnum")

if [ -n "$(git status --porcelain)" ]; then
  echo "커밋하지 않은 변경이 있습니다. 먼저 정리하세요." >&2
  exit 1
fi

git fetch -q origin main

line=$(git show "origin/main:$TASKS" | grep -E "^\| $task \|" || true)
if [ -z "$line" ]; then
  echo "$TASKS에 $task 줄이 없습니다. 새 작업이면 이 브랜치에서 줄을 더합니다 (9장 \"새 작업\")."
elif printf '%s' "$line" | grep -Eq '✅ *\| *$'; then
  echo "$task는 이미 끝난 작업입니다(✅). 새 일은 새 T-번호로 합니다." >&2
  exit 1
fi

# 제목이 "[종류] T-번호 "로 시작하는 이슈만 센다. "계획 안 함"으로 닫힌 이슈는 세지 않는다.
issues=$(gh issue list --state all --search "\"$task\" in:title" --json number,state,stateReason,title \
  --jq ".[] | select(.title | test(\"^\\\\[[a-z]+\\\\] $task( |$)\")) | select(.stateReason != \"NOT_PLANNED\") | \"\\(.number) \\(.state)\"")
open=$(printf '%s\n' "$issues" | awk '$2=="OPEN"{print $1; exit}')
closed=$(printf '%s\n' "$issues" | awk '$2=="CLOSED"{print $1; exit}')
if [ -z "$open" ] && [ -n "$closed" ]; then
  echo "$task의 이슈 #$closed는 완료로 닫혀 있습니다. 끝난 작업이니 새 일은 새 T-번호로 합니다." >&2
  exit 1
fi

# 원격에 같은 브랜치가 있는지 본다. 2는 "없음", 그 밖의 실패(네트워크, 인증)는 멈춘다.
remote=0
git ls-remote --exit-code -q --heads origin "$branch" >/dev/null || remote=$?

if git show-ref -q --verify "refs/heads/$branch"; then
  git switch -q "$branch"
  echo "로컬 브랜치 $branch로 옮겼습니다."
elif [ "$remote" -eq 0 ]; then
  git fetch -q origin "$branch"
  git switch -q "$branch"
  echo "원격 브랜치 $branch를 이어받았습니다."
elif [ "$remote" -eq 2 ]; then
  git switch -q --no-track -c "$branch" origin/main
  echo "브랜치 $branch를 origin/main에서 만들었습니다. 첫 푸시는 git push -u origin $branch 입니다."
else
  echo "원격 브랜치를 확인하지 못했습니다(git ls-remote 종료 코드 $remote). 네트워크와 로그인을 확인하세요." >&2
  exit 1
fi

if [ -n "$open" ]; then
  echo "이슈: #$open (열림)"
else
  echo "이슈: 없음. start 스킬 4단계대로 만듭니다."
fi
