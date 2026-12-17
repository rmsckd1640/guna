# 지금 상태

마지막으로 고친 날: 2026-12-17

## 되는 것
- 초기 설정 끝 (T-01, 02, 04~07, 12). DB 스키마는 `V1__create_tables.sql` (T-11). `./gradlew check`가 로컬, pre-push, CI에서 돈다.
- `GET /api/health` (T-10). 오류는 `ApiException`과 전역 처리기로 `ProblemDetail`, `/api` 응답은 `Cache-Control: no-store`.
- `main`은 ruleset으로 보호한다. PR로만(squash) 합치고, CI가 통과해야 합칠 수 있다.

## 진행 중
- 없음

## 다음
1. T-13 화면 파일 옮기기 (M1 마지막). 응답 헤더와 `robots.txt`도 여기서.

## 아직 확인 안 한 것
- 스트리밍 없이 `max_tokens 16000`으로 부를 때 SDK가 막는지, 시간이 얼마나 걸리는지는 T-30에서 잰다 (설계서 5.2, 5.3).
- structured outputs와 `effort`를 자바에서 한 요청에 함께 넣는 방법은 확인 못 했다. T-30에서 확인한다.
- 429의 `retry-after` 대기가 길 때 5분 복구를 넘기지 않게 하는 방법은 T-31에서 정한다.
- 실제 AI 호출은 아직 안 해 봤다. API 키 파일은 이 폴더에 없고, 호출할 때 직접 넣는다.
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
