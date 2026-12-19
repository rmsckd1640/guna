---
name: finish
description: 그랬구나 저장소에서 작업을 끝낼 때 쓴다. 끝났다고 말하기 전, PR을 열기 전에 이 절차를 따른다. 검사, 문서 맞추기, PR, AI 리뷰까지 한다.
---

# 작업 끝내기

규칙은 `docs/05-conventions.md` 9장을 따른다. 순서대로 하고, 한 단계라도 실패하면 고친 뒤 그 단계부터 다시 한다.

## 1. 검사
`./gradlew check`를 돌리고 출력 끝부분을 보여 준다. 포맷 검사가 실패하면 `./gradlew spotlessApply`를 돌린다.

## 2. 문서 맞추기
- 바꾼 이름, 값, 동작을 `docs/`, `README.md`, `CLAUDE.md`, 코드 주석에서 검색한다. 구조나 흐름을 바꿨으면 그림도 본다. 어긋나는 문장은 고친다.
- 작업 중에 찾은 상관없는 일은 9장 "작업 중에 찾은 일"대로 적어 둔다.
- `docs/04-tasks.md`에서 이 작업의 "완료" 칸에 ✅를 붙인다.

## 3. 커밋, 푸시, PR
- 작업 브랜치에 묻지 않고 커밋하고 푸시한다. 첫 푸시는 `git push -u origin HEAD`.
- 이 브랜치의 PR이 이미 열려 있으면(`gh pr view`) 푸시만 하고 넘어간다. 없으면 `gh pr create`로 연다. 라벨은 종류 하나, 본문은 `.github/pull_request_template.md`를 채우고 `Closes #이슈번호`를 적는다.

## 4. AI 리뷰
- Agent 도구로 새 에이전트를 띄워 리뷰한다. 직접 하지 않는다. 에이전트에게는 PR 번호와 규칙 문서(`CLAUDE.md`, `docs/05-conventions.md`)만 넘기고 `/code-review --comment --include-nits --include-pre-existing <PR 번호>`를 돌리게 한다.
- 다시 리뷰면 `--include-pre-existing`을 빼고, 고친 커밋을 알려 주며 그 커밋이 바꾼 줄에 대한 지적만 달게 한다. 앞 댓글과 답글을 먼저 읽게 한다.
- 결과가 오면 9장 "AI 리뷰"대로 모든 지적을 표 하나로 보이고, 사용자의 답을 받은 뒤 반영하고 답글을 단다.

## 5. 끝 보고
PR 주소, 검사 결과, 리뷰 처리 결과를 짧게 알린다. 합치기는 사용자가 한다.
