# 지금 상태

마지막으로 고친 날: 2026-12-17

## 되는 것
- 초기 설정 끝 (T-01, 02, 04~07, 12). DB 스키마는 `V1__create_tables.sql` (T-11). `./gradlew check`가 로컬, pre-push, CI에서 돈다.
- `GET /api/health` (T-10). 오류는 `ApiException`과 전역 처리기로 `ProblemDetail`.
- Anthropic 호출 `AnthropicInterpreter` (T-30). 키(`ANTHROPIC_API_KEY`)가 있을 때만 만들어진다. 프로필이 `local`이 아니면 키가 없을 때 앱이 뜨지 않는다. `bootRun`과 `test`는 `local`을 고른다. 아직 아무 데서도 부르지 않는다 (T-31에서 `AnswerJobs`가 부른다). 실제 호출 시간 재기는 `GUNA_REAL_CALL=1`일 때만 도는 `RealCallTimingTest`로 한다.
- 응답 저장 `POST /api/sessions/{id}/feedback` (T-25). 같은 사람이 다시 보내면 고친다.
- 다시 시도 `POST /api/sessions/{id}/retry` (T-24). `error`일 때만 되고 기한은 늘리지 않는다.
- B의 글 받기 `POST /api/sessions/{id}/b` (T-23). 답 만들기는 자리(`AnswerJobs`)만 있고 아무것도 안 한다. 그래서 로컬에서 B가 쓰면 `generating`에 머문다. 멈춘 생성 복구(T-34)도 아직 없어 `error`로도 바뀌지 않는다. 그래서 로컬에서는 다시 시도(T-24)를 화면으로 해 볼 수 없다. T-31에서 채운다.
- 상태 조회 `GET /api/sessions/{id}` (T-22). 링크 기한이 지나면 `404`. `mock` 칸은 T-32에서.
- 세션 만들기 `POST /api/sessions` (T-21). 하루 상한(T-43), 요청 제한(T-42), 접속 기록(T-41)은 아직 없다. 시각은 `Clock` 빈에서 얻는다.
- 입력 다듬기와 확인 (T-20). `InputRules`가 R-01~R-06을 맡고, 세션 API(T-21~)가 이것을 쓴다. 본문 64KB 초과는 필터가 `413`. 깨진 JSON, 415, `/error`까지 모든 오류가 한국어 `ProblemDetail`.
- 화면 (T-13). `/`, `/s/{id}`, 그 밖의 화면 주소는 `index.html`, `/privacy`는 `privacy.html`. 모든 응답에 설계서 4.3의 헤더(HSTS, CSP 전체 제외), `robots.txt`는 `/api/`만 막는다.
- `main`은 ruleset으로 보호한다. PR로만(squash) 합치고, CI가 통과해야 합칠 수 있다.

## 진행 중
- 없음

## 다음
1. T-31 결과 처리. `AnswerJobs`를 채워 실제로 부르고 결과를 저장한다. 형식 검사, 1회 자동 재생성, 최악 시간 상한을 함께 정한다.

## 아직 확인 안 한 것
- 429의 `retry-after` 대기가 길 때와 자동 재생성을 더했을 때 5분 복구를 넘기지 않게 하는 방법은 T-31에서 정한다.
- 실제 호출은 지어낸 사례 3건만 해 봤다 (설계서 5.2의 측정). 칸 안에 괄호와 영어 문장이 섞인 것이 1건 있었고, 얼마나 자주 생기는지는 모른다 (T-35).
- 키는 이 폴더의 `.env`에 사용자가 넣는다. 스프링은 이 파일을 저절로 읽지 않으므로, 실제로 부르려면 `set -a; source .env; set +a` 뒤에 실행한다. 편하게 바꿀지는 T-32에서 본다.
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
