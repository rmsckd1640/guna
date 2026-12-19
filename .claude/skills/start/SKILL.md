---
name: start
description: 그랬구나 저장소에서 작업을 시작할 때 쓴다. 세션의 첫 작업이거나, 사용자가 T-번호 작업을 하자고 하면 코드를 고치기 전에 이 절차를 따른다.
argument-hint: "[T-번호]"
---

# 작업 시작

받은 값: `$ARGUMENTS` (비어 있을 수 있다)

먼저 `docs/05-conventions.md` 9장을 읽는다. 규칙은 거기에만 있고, 여기에는 순서와 명령만 있다.

## 1. 상태 읽기
`git log --oneline -10`, `git status`, 열린 이슈와 담당자(`gh issue list --json number,title,assignees`), 열린 PR(`gh pr list`)을 본다. 다른 작업 브랜치에 있거나 커밋하지 않은 파일이 있으면 멈추고 묻는다.

## 2. 할 일 정하기
- T-번호를 받았으면 `docs/04-tasks.md`에서 그 줄을 찾는다.
- 받지 않았으면 9장 "작업 고르기"에 맞는 작업 몇 개를 제안하고, 정해지면 그 작업의 T-번호를 쓴다.
- 작업 목록에 없는 일이면 9장 "새 작업"대로 번호를 정한다. 이슈 확인: `gh issue list --state all --search "T-번호 in:title"`
- "운영자" 작업이면 AI가 할 일과 사용자가 할 일을 나눠 말한다.

## 3. 미정 항목
`docs/01-prd.md` 11장(D 목록)에서 이 작업의 "관련" 칸에 적힌 D-번호와 작업에 걸리는 미정 항목을 본다. 미정이면 고치기 전에 묻는다.

## 4. 이슈와 브랜치
이슈: 같은 T-번호의 열린 이슈가 있으면 새로 만들지 않는다. 그 이슈에 담당자가 있으면 멈추고 묻고, 없으면 `gh issue edit 이슈번호 --add-assignee @me`로 담당자를 정한다. 이슈가 없으면 아래처럼 만든다. 본문은 따옴표 친 heredoc으로 넘겨 백틱과 `$`가 셸에서 풀리지 않게 한다.

```
gh issue create --title "[종류] T-번호 작업 이름" --label 종류 --assignee @me --body-file - <<'EOF'
### 작업
docs/04-tasks.md T-번호

### 배경
왜 하는지 한두 문장

### 할 일
- [ ] 할 일 하나
EOF
```

브랜치: `git switch main && git pull --ff-only` 뒤 `git switch -c 종류/t번호-영어-설명`

작업 목록에 이 작업의 줄이 없으면 이 브랜치에서 `docs/04-tasks.md`에 더한다.

## 5. 시작 보고
작업, 완료 조건, 이슈 번호, 브랜치, 할 일 순서를 짧게 알린다.
