# 현재 상태

마지막으로 고친 날: 2026-12-19

## 구현 완료
- 다시 시도 뒤 화면 (T-55). 오류 화면에서 "다시 시도하기"를 누르면 만드는 중 화면(S-04)으로 바뀐다. 화면 코드는 그려 둔 화면(`shown`)을 기억해 같은 화면을 다시 그리지 않는데, 오류·결과·B 작성·페이지 없음 화면을 그릴 때 이 값을 바꾸지 않아 오류 화면이 남던 것을 고쳤다.
- AI 작업 도구 (T-08). AI가 자바 파일을 고치면 `.claude/hooks/format-java.sh`가 그 파일 하나만 포맷을 맞춘다(`-PspotlessIdeHook`, 1초 안팎). 작업 시작과 끝 절차는 `.claude/skills/`의 `start`, `finish` 스킬에 있고 `CLAUDE.md`는 그것을 가리킨다. 다음 작업부터 `/start T-55`, `/finish`로 써 보며 다듬는다.
- 글꼴을 서버에 두기 (T-54). 화면은 Pretendard 1.3.9 조각 파일(92개, 2.9MB)을 `/fonts/pretendard-1.3.9/`에서 불러온다. 브라우저는 화면에 쓰인 글자가 든 조각만 받는다. 글꼴 파일만 1년 캐시(`ScreenConfig`)하고, 없는 글꼴 주소는 `no-store` 404다. 사용 허가 문서(`LICENSE.txt`, SIL OFL 1.1)를 같은 폴더에 둔다.
- 초기 설정 끝 (T-01, 02, 04~07, 12). DB 스키마는 `V1__create_tables.sql` (T-11), `V2__llm_calls_format_error.sql` (T-33). `./gradlew check`가 로컬, pre-push, CI에서 돈다.
- `GET /api/health` (T-10). 오류는 `ApiException`과 전역 처리기로 `ProblemDetail`.
- 결과 처리 (T-31). B가 글을 내거나 다시 시도하면 `ExecutorAnswerJobs`가 `answerExecutor`(부트 빌더, 가상 스레드)에서 `AnswerWork`를 돌린다. 짧은 글(R-67)은 AI 없이 글 부족, 형식이 깨진 답은 시작 2분 안이면 1번 다시 만든다. 오류는 상태 코드로 `temporary`·`capacity`로 나눈다 (설계서 5.3). 저장은 같은 `generation`일 때만, 결과 기한은 답이 온 때부터 7일.
- 멈춘 생성 복구 (T-34). 1분마다 5분 넘은 `generating`을 `error`(`temporary`)로 바꾼다 (`StuckRecovery`, 첫 예약 작업). 앱이 꺼질 때 도는 답 만들기를 30초까지 기다리고, 그동안 DB 연결이 살아 있다. 가상 스레드는 앱 전체에 켰다.
- 사용 방법 문구 (T-51). 그림의 자물쇠 줄을 빼고, "적은 글은 상대방에게 보이지 않아요."를 1단계 설명에 한 번만 굵게 둔다. 화면에 보이는 "상대"는 "상대방"으로 맞췄다. 사용 방법 팝업은 머리줄 아래 본문만 스크롤된다. 스크롤 막대는 얇고 연한 색(`--line`)이다. 처리방침 링크는 내용이 짧으면 화면 바닥에 붙는다.
- 화면 문구 (T-50). 서버가 문구를 주지 않으면(연결 끊김 등) 작성 화면이 "연결이 원활하지 않아요. 잠시 뒤 다시 시도해주세요."를 채운다. 안내 문구는 가운데 정렬. S-02에 "3일 안에 B가 쓰지 않으면 지워져요.", S-05에 "이 링크는 7일 뒤 닫혀요."가 있다. 3일과 7일은 화면에 글자로 적혀 있어, `guna.session.wait-for-b`(3일)나 `result-view`(7일)를 바꾸면 화면 문장도 같이 고쳐야 한다.
- 하루 집계 (T-44). `DailyStats`가 1시간마다 한국 시간으로 어제를 다시 세어 `daily_stats`에 덮어쓴다. 오류는 `error`와 `format_error`만 세고, 글 부족과 거절은 넣지 않는다. 모델은 그날 가장 많이 부른 것. 주기는 `guna.stats.every`.
- 하루 생성 상한 (T-43). `DailyCap`이 한국 시간 자정부터 `llm_calls` 줄 수를 세어, 상한(`DAILY_GENERATION_CAP`, 초안 200)에 닿으면 A-01은 글 확인 뒤 `503`, 답 만들기는 부르기 직전마다(다시 만들기 포함) 보고 `error`(`capacity`)로 끝낸다. 동시에 돌면 몇 건 넘을 수 있다.
- 요청 횟수 제한 (T-42). `RateLimitFilter`가 같은 IP의 보내는 요청(A-01, A-03, A-04, A-05)을 합쳐 1분에 10번까지 받고(IPv6는 /64로 묶음), 넘으면 `429`와 `Retry-After`를 준다. 슬라이딩 창, 카운터는 메모리(`RateLimiter`), 막은 요청은 세지 않는다. 값은 `guna.rate-limit`. 테스트에서는 `build.gradle.kts`가 횟수를 크게 푼다.
- 접속 기록 순서 (T-45). `AccessLogFilter`는 응답 본문을 모아 두었다가 기록을 넣은 뒤 내보낸다. 전에는 응답이 기록보다 먼저 손님에게 닿을 수 있어 `AccessLogTest`가 가끔 실패했다. `/`는 forward 대신 `HomeController`가 `index.html`을 바로 준다(Tomcat이 forward 뒤 응답을 닫기 때문). `AccessLogTest`에 기록을 0.3초 늦추는 DB 트리거로 순서를 확인하는 테스트가 있다.
- 접속 기록 (T-41). `AccessLogFilter`가 화면 첫 접속(`/`, `/privacy`, `/s/{id}`)과 보내는 요청(A-01, A-03, A-04, A-05)을 응답 코드와 함께 `access_logs`에 남긴다. 주소의 세션 번호는 `{id}`로 바꾼다. 막힌 요청(`429`, `413`)도 남는다. IP는 `getRemoteAddr()`만 읽는다.
- 삭제 작업 (T-40). `Cleanup`이 1시간마다 `expires_at`이 지난 세션과 그 세션의 응답·호출 기록을 한 트랜잭션에서 지우고, 90일 지난 응답·접속 기록·호출 기록도 지운다. 보관 기한(`expires_at`)은 B를 받을 때 자바에서 `만든 때 + 90일`로 계산한다. 기간은 `guna.retention`과 `guna.session.keep`.
- 지시문 시험 (T-35). `PromptSuiteTest`가 사례 22개를 실제로 돌려 `build/prompt-suite.md`에 결과를 쓴다. 형식 실패는 이유(`json`, `status`, `blank`, `control`, `bracket`)와 칸 이름만 로그에 남기고, 원문은 시험 결과 파일에만 쓴다. 널 문자 같은 제어 문자도 형식 실패로 본다. 저장할 때 칸 앞뒤 공백만 지운다. AI 답의 칸을 `a_feeling`, `b_feeling`으로 펼친 뒤 형식 실패가 7번(28호출)에서 0번(22호출)이 됐다. effort는 `medium`을 둔다(`high`도 5번이라 효과가 적었다).
- 호출 기록 (T-33). 실제로 부를 때마다(다시 만들기 포함) `llm_calls`에 한 줄. 형식 실패는 `format_error`로 따로 남는다 (V2). 응답을 못 받은 호출은 토큰이 비어 있다. 예시 결과 모드와 짧은 글은 남기지 않는다.
- 예시 결과 모드 (T-32). 어떤 AI를 쓸지는 `AiConfig` 한 곳에서 정한다. 키가 있으면 실제 호출, 키가 없고 local(prod 아님)이면 `ExampleInterpreter`가 1.8초 뒤 고정 문장을 준다. 그 밖에는 앱이 뜨지 않는다. 예시 결과 모드면 A-02 응답에 `"mock": true`가 붙는다. 테스트의 앱은 셸에 키가 있어도 키 없이 뜬다 (`build.gradle.kts`). `GUNA_REAL_CALL=1`일 때만 도는 지시문 시험(`PromptSuiteTest`)은 예외로 셸의 키를 넣는다.
- Anthropic 호출 `AnthropicInterpreter` (T-30). `bootRun`과 `test`는 `local`을 고른다. 실제 호출은 `GUNA_REAL_CALL=1`일 때만 도는 지시문 시험 `PromptSuiteTest`로 한다 (T-35).
- 응답 저장 `POST /api/sessions/{id}/feedback` (T-25). 같은 사람이 다시 보내면 고친다.
- 다시 시도 `POST /api/sessions/{id}/retry` (T-24). `error`일 때만 되고 기한은 늘리지 않는다.
- B의 글 받기 `POST /api/sessions/{id}/b` (T-23).
- 상태 조회 `GET /api/sessions/{id}` (T-22). 링크 기한이 지나면 `404`.
- 세션 만들기 `POST /api/sessions` (T-21). 시각은 `Clock` 빈에서 얻는다.
- 입력 다듬기와 확인 (T-20). `InputRules`가 R-01~R-06을 맡고, 세션 API(T-21~)가 이것을 쓴다. 본문 64KB 초과는 필터가 `413`. 깨진 JSON, 415, `/error`까지 모든 오류가 한국어 `ProblemDetail`.
- 화면 (T-13). `/`, `/s/{id}`, 그 밖의 화면 주소는 `index.html`, `/privacy`는 `privacy.html`. 모든 응답에 설계서 4.3의 헤더(HSTS, CSP 전체 제외), `robots.txt`는 `/api/`만 막는다.
- `main`은 ruleset으로 보호한다. PR로만(squash) 합치고, CI가 통과해야 합칠 수 있다.

## 진행 중인 작업
- 없음

## 다음 작업
1. T-58 CSP 켜기. (T-56은 D-16이 정해지면 한다. T-52, T-53은 운영자가 정한다.)

## 미결 사항과 알려진 제약
- 하루 집계를 보는 화면이나 도구는 없다. 운영자가 DB에서 `daily_stats`를 직접 조회한다.
- 하루 상한 200건은 초안이다 (D-5). 공개 전 1단계에서 호출 한 번의 비용을 잰 뒤 월 예산에 맞춰 `DAILY_GENERATION_CAP`을 다시 정한다.
- `capacity` 오류와 하루 상한에 닿은 것을 운영자에게 알리는 도구가 없다 (D-17). 지금은 경고 로그뿐이다. 하루 상한은 답 만들기와 세션 만들기 거절 모두 경고 로그를 남긴다.
- 운영에 올릴 때 `server.forward-headers-strategy: native`와 프록시 대역(`server.tomcat.remoteip.*`)을 설정하지 않으면 모든 접속 기록이 호스팅 프록시의 IP 하나로 남고, 모든 사용자가 요청 횟수 제한 하나(1분 10번)를 나눠 쓴다 (D-2).
- 꺼질 때 기다리는 30초는 가정이다. 호스팅의 강제 종료 시간을 D-2에서 확인한다.
- 지시문 시험은 사례 22개로 한 번씩 돌린 결과다. 형식 실패 0번은 "크게 줄었다"로 본다. 제한 시간 30초는 실제 긴 글로 다시 재 본다 (지금까지 가장 긴 호출은 9.9초). 잴 때는 `PromptSuiteTest`에 긴 글 사례를 넣고, 제한 시간(`GUNA_AI_TIMEOUT`)을 늘리고 재시도(`GUNA_AI_MAX_RETRIES=0`)를 꺼서 돌린다.
- 자기 마음 칸에 자기 글을 16~22자 그대로 인용한 답이 사례 22개 중 3개 나온다 (P-2). 상대가 그 문장을 그대로 보게 된다. 허용할지, 지시문으로 막을지 정하지 않았다.
- 키는 이 폴더의 `.env`에 사용자가 넣는다. 스프링은 이 파일을 저절로 읽지 않으므로, 실제로 부르려면 `set -a; source .env; set +a` 뒤에 실행한다. 자동으로 읽게 하지 않기로 했다 (설계서 9).
- T-32 전 점검에서 나중으로 미룬 것 중 작업 번호가 없는 것은 둘이다. 스프링 오류를 한국어로 바꿀 때 `Allow` 같은 응답 헤더가 빠진다(`ApiExceptionHandler`). 쓰지 않는 validation 의존성과 지난 주석(`AiReply`)이 남아 있다.
- 상태·결과값(`state`, `result_status`, `outcome` 등)을 자바에서 문자열로 다룬다. MVP 배포 뒤 `enum`으로 바꾸는 정리 작업을 한다 (DB 값은 그대로).
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않는다. 그때는 `docker compose down -v`로 지우고 다시 띄운다 (로컬 데이터가 모두 지워짐).
