# 그랬구나

갈등을 겪은 두 사람이 따로 쓴 글을 AI가 읽고, 각자의 마음과 제안을 돌려주는 웹 서비스. Spring Boot 4.2, Java 25.

# 명령
- 전체 검사: `./gradlew check` (Docker 필요). 끝났다고 말하기 전에 실행하고 출력을 보여 준다.
- 포맷 검사가 실패하면 손으로 고치지 않고 `./gradlew spotlessApply`를 실행한다.
- 테스트 하나: `./gradlew test --tests 'com.guna.GunaApplicationTests'`
- 실행: `./gradlew bootRun` (Docker 필요. `compose.yaml`의 Postgres가 자동으로 뜬다)

# 규칙
- 시작할 때 `docs/STATE.md`와 `git log --oneline -10`을 읽고 할 일 하나를 제안한다. 끝날 때 `docs/STATE.md`를 고쳐 쓴다. 한 일의 기록은 커밋 메시지로 남긴다.
- 끝났다고 말하기 전에 바꾼 동작과 어긋나는 문서가 없는지 찾는다. 바꾼 이름, 값, 동작을 저장소의 모든 문서에서 검색한다. 구조나 흐름을 바꿨으면 그림도 본다. 어긋나면 같은 PR에서 고친다.
- 작업을 시작할 때 기획서 11장(D 목록)에 그 작업에 걸리는 미정 항목이 있으면 먼저 묻는다.
- 작업은 `docs/04-tasks.md`의 T-번호 하나씩, 그 번호의 브랜치에서 한다. `main`에 직접 커밋하지 않는다.
- 작업 브랜치의 커밋과 푸시는 묻지 않고 한다. 합치기, 강제 푸시, 브랜치 삭제, 저장소 설정 변경은 먼저 묻는다.
- 이슈 제목은 `[feat] T-21 세션 만들기`, 브랜치는 `feat/t21-create-session`, 커밋과 PR 제목은 Conventional Commits로 `feat: 세션 만들기`처럼 쓰고 T-번호는 넣지 않는다. 종류는 `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`이고 라벨도 같다. PR 본문은 `.github/pull_request_template.md`를 채운다.
- PR을 열면 바로 `/code-review --comment`로 리뷰를 PR 댓글로 단다. 리뷰어에게는 diff와 규칙 문서만 준다. 리뷰어는 이 diff 때문에 틀려진 문서 문장도 지적한다. 지적마다 내 추천과 이유를 보여 주고, 사용자가 정한 대로 고치거나 두고, 고침 또는 안 고침과 이유를 답글로 단다. 지적이 없으면 "리뷰함, 지적 없음"을 남긴다. 중요(important) 지적을 고쳤으면 고친 커밋만 다시 리뷰한다. 다시 한 리뷰도 같은 방식으로 PR에 남긴다. 고친 중요 지적이 없으면(사소한(nit) 지적만 고쳤거나 중요 지적을 모두 두기로 정했으면) 다시 리뷰하지 않는다. 등급은 리뷰어가 붙인 것을 따르고, 없으면 중요로 본다.
- 자세한 규칙은 `docs/05-conventions.md`, 동작 기준은 `docs/02-functional-spec.md`와 `docs/03-tech-design.md`.
- 사용자에게는 한국어로, 짧고 쉬운 문장으로 답한다.

- 부트 4 기준으로 짠다. Jackson 3이라 패키지는 `tools.jackson`이고, 애너테이션만 `com.fasterxml.jackson.annotation`이다.
- DB는 `JdbcClient`로 SQL을 직접 쓴다. JPA와 Spring Data를 쓰지 않는다.
- AI 호출은 `com.anthropic:anthropic-java`를 쓴다. Spring AI를 쓰지 않는다.
- Lombok을 쓰지 않는다. 요청·응답 모양은 `record`로 만든다.
- 지금 시각은 `Instant.now()` 대신 주입받은 `Clock`에서 얻는다.
- 숫자 제한(글자 수, 기한, 횟수)은 코드에 적지 않고 `application.yml` + `@ConfigurationProperties`로 읽는다. `.properties` 설정 파일은 쓰지 않는다.
- 응답은 감싸지 않는다. 오류 응답은 RFC 9457 `ProblemDetail`이고, 한국어 문장은 `detail`에 넣는다.
- 예상한 오류는 `ApiException(상태, 문장)`으로 던지고 `@RestControllerAdvice` 하나가 바꾼다. 스프링이 만든 오류도 `detail`을 한국어 문장으로 바꾼다. 필터(429, 64KB 초과)와 `/error`는 같은 모양을 직접 쓴다.
- API 응답과 화면 파일은 `Cache-Control: no-store`.
- DB가 걸린 테스트는 Testcontainers로 실제 Postgres에 붙인다. AI 호출만 가짜로 바꾼다. 테스트 이름은 `@DisplayName`에 한국어 문장으로 적는다.

# 함정
AI가 같은 실수를 두 번 하면 여기에 한 줄 더한다.

- 지시문(`src/main/resources/prompts/interpret-prompt.md`)은 바꿀 문장을 먼저 보여 주고 승인받는다. 조건은 한 줄로, 한 번에 하나만 더한다.
- 한 사람이 쓴 글과 고른 관계는 어떤 API 응답에도 넣지 않는다 (R-20, R-24).
- 로그와 오류 추적에는 글, 별칭, 한 줄, 관계, 요청 본문, `e.getMessage()`를 남기지 않는다. 남겨도 되는 것은 `docs/05-conventions.md` 6장의 목록뿐이다 (R-22).
- 화면(`src/main/resources/static/index.html`)은 정상 응답의 최상위 칸과 오류 응답의 `detail`을 바로 읽는다. 응답 모양을 바꾸면 화면이 깨진다.
- 한 번 적용한 Flyway 파일은 고치지 않는다. 새 `V{번호}__{설명}.sql`을 만든다.
- 셸 명령에 `.env`라는 글자가 들어가면(`.env.example` 제외) 훅이 막는다. 문서를 고칠 때는 파일 편집 도구를 쓴다.
