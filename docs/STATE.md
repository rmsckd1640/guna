# 지금 상태

마지막으로 고친 날: 2026-12-17

## 되는 것
- 초기 설정 끝 (T-01, 02, 04~07, 12). `./gradlew check`가 로컬, pre-push, CI에서 돈다.
- `main`은 ruleset으로 보호한다. PR로만(squash) 합치고, CI가 통과해야 합칠 수 있다.

## 진행 중
- 없음

## 다음
1. T-10 `/api/health` (작업 목록 M1). 이슈부터 만든다.
2. 설계 문서 고칠 것: SQL `now()`를 `Clock`으로, `generation` 칸, V1 스키마(identity, UNIQUE, 인덱스, CHECK), 보안 헤더, 결과 링크 막기(`robots.txt`, `noindex`, `SecureRandom`), structured outputs, SDK 재시도·시간 제한, 예외 로그 규칙, AI 호출은 트랜잭션 밖에서. T-번호를 붙여 작업 목록에 넣는다. structured outputs와 SDK 내용은 원문을 확인한 뒤 쓴다.
3. 정할 것은 기획서 11장(D-목록)에 있다.

## 아직 확인 안 한 것
- 실제 AI 호출은 아직 안 해 봤다. API 키 파일은 이 폴더에 없고, 호출할 때 직접 넣는다.
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
