# 지금 상태

마지막으로 고친 날: 2026-12-18

## 되는 것
- 초기 설정 끝 (T-01, 02, 04~07, 12). DB 스키마는 `V1__create_tables.sql` (T-11). `./gradlew check`가 로컬, pre-push, CI에서 돈다.
- `GET /api/health` (T-10). 오류는 `ApiException`과 전역 처리기로 `ProblemDetail`.
- 결과 처리 (T-31). B가 글을 내거나 다시 시도하면 `ExecutorAnswerJobs`가 가상 스레드에서 `AnswerWork`를 돌린다. 짧은 글(R-67)은 AI 없이 글 부족, 형식이 깨진 답은 시작 2분 안이면 1번 다시 만든다. 오류는 상태 코드로 `temporary`·`capacity`로 나눈다 (설계서 5.3). 저장은 같은 `generation`일 때만, 결과 기한은 답이 온 때부터 7일. 키가 없는 local에서는 `temporary` 오류가 된다 (T-32에서 예시 결과로 바꾼다).
- Anthropic 호출 `AnthropicInterpreter` (T-30). 키(`ANTHROPIC_API_KEY`)가 있을 때만 만들어진다. 프로필이 `local`이 아니면 키가 없을 때 앱이 뜨지 않는다. `bootRun`과 `test`는 `local`을 고른다. 실제 호출 시간 재기는 `GUNA_REAL_CALL=1`일 때만 도는 `RealCallTimingTest`로 한다.
- 응답 저장 `POST /api/sessions/{id}/feedback` (T-25). 같은 사람이 다시 보내면 고친다.
- 다시 시도 `POST /api/sessions/{id}/retry` (T-24). `error`일 때만 되고 기한은 늘리지 않는다.
- B의 글 받기 `POST /api/sessions/{id}/b` (T-23).
- 상태 조회 `GET /api/sessions/{id}` (T-22). 링크 기한이 지나면 `404`. `mock` 칸은 T-32에서.
- 세션 만들기 `POST /api/sessions` (T-21). 하루 상한(T-43), 요청 제한(T-42), 접속 기록(T-41)은 아직 없다. 시각은 `Clock` 빈에서 얻는다.
- 입력 다듬기와 확인 (T-20). `InputRules`가 R-01~R-06을 맡고, 세션 API(T-21~)가 이것을 쓴다. 본문 64KB 초과는 필터가 `413`. 깨진 JSON, 415, `/error`까지 모든 오류가 한국어 `ProblemDetail`.
- 화면 (T-13). `/`, `/s/{id}`, 그 밖의 화면 주소는 `index.html`, `/privacy`는 `privacy.html`. 모든 응답에 설계서 4.3의 헤더(HSTS, CSP 전체 제외), `robots.txt`는 `/api/`만 막는다.
- `main`은 ruleset으로 보호한다. PR로만(squash) 합치고, CI가 통과해야 합칠 수 있다.

## 진행 중
- 없음

## 다음
1. T-32 예시 결과 모드. 키가 없는 local에서 1.8초 뒤 예시 결과가 나오게 한다. 키 파일을 편하게 읽는 방법도 함께 본다.

## 아직 확인 안 한 것
- 하루 상한(R-51)은 아직 보지 않는다 (T-43). 호출 기록(`llm_calls`)도 아직 남기지 않는다 (T-33). 그때까지 결과와 형식 실패는 로그로만 본다.
- `capacity` 오류를 운영자에게 알리는 도구가 없다 (D-17). 지금은 경고 로그뿐이다.
- 멈춘 생성 복구(T-34)가 아직 없다. 저장하지 못하고 끝난 작업(앱이 꺼짐, 기한이 지난 뒤 온 답)은 `generating`에 남는다.
- 실제 호출은 지어낸 사례 3건만 해 봤다 (설계서 5.2의 측정). 칸 안에 괄호와 영어 문장이 섞인 것이 1건 있었고, 얼마나 자주 생기는지는 모른다 (T-35). 제한 시간 30초도 실제 긴 글로 다시 재 본다.
- 키는 이 폴더의 `.env`에 사용자가 넣는다. 스프링은 이 파일을 저절로 읽지 않으므로, 실제로 부르려면 `set -a; source .env; set +a` 뒤에 실행한다. 편하게 바꿀지는 T-32에서 본다.
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
