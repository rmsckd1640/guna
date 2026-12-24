# 그랬구나

이야기할수록 제자리인 두 사람이 따로 쓴 글을 AI가 읽고, 서로의 입장을 헤아려 전하고 타협점을 제안하는 웹 서비스. Spring Boot 4.2, Java 25.

# 명령
- 전체 검사: `./gradlew check` (Docker 필요). 끝났다고 말하기 전에 실행하고 출력을 보여 준다.
- 포맷 검사가 실패하면 손으로 고치지 않고 `./gradlew spotlessApply`를 실행한다. 자바 파일을 고치면 훅(`.claude/hooks/format-java.sh`)이 그 파일의 포맷을 맞춘다.
- 테스트 하나: `./gradlew test --tests 'com.guna.GunaApplicationTests'`
- 실행: `./gradlew bootRun` (Docker 필요. `compose.yaml`의 Postgres가 자동으로 뜬다)

# 작업 흐름
- 작업은 하나씩 브랜치에서 한다. `docs/04-tasks.md`에 있는 일이면 그 T-번호를 브랜치 이름에 넣는다. `main`에 직접 커밋하지 않는다. 작업을 시작하기 전과 끝났다고 말하기 전에 개발 규칙 9장의 순서를 읽고 따른다. 사용자가 따로 말하지 않아도 같다.
- 작업 흐름 규칙은 `docs/05-conventions.md` 9장과 11장, 코드 규칙은 1~8장, 동작 기준은 `docs/02-functional-spec.md`와 `docs/03-tech-design.md`에 있다.
- 문서는 내용마다 주인이 하나다 (README "문서" 표). 다른 문서의 내용은 다시 적지 않고 장 번호로 가리킨다.
- 작업 중에 찾은 상관없는 일은 지금 PR에서 고치지 않고 적어 둔다 (어디에 적는지는 개발 규칙 9장).
- 리뷰는 직접 하지 않고 새 에이전트에게 변경과 규칙 문서만 주어 맡긴다 (개발 규칙 9장 "AI 리뷰").
- 작업 브랜치의 커밋과 푸시는 묻지 않고 한다. 합치기, 강제 푸시, 브랜치 삭제, 저장소 설정 변경은 먼저 묻는다.
- 커밋과 PR 제목은 `feat: 세션 만들기`처럼 쓰고 T-번호는 넣지 않는다.
- 작업 흐름 규칙(개발 규칙 9장·11장, 이 "작업 흐름" 칸)은 같은 불편을 실제로 두 번 겪었을 때만 고친다. 처음이면 개발 규칙 12장에 한 줄로 적어 둔다. 사용자가 바로 고치자고 하면 그때 고친다. 틀리거나 서로 어긋나는 문장, 돌지 않는 명령은 바로 고친다.
- 사용자에게는 한국어로, 짧고 쉬운 문장으로 답한다.

# 코드 규칙
- 부트 4 기준으로 짠다. Jackson 3이라 패키지는 `tools.jackson`이고, 애너테이션만 `com.fasterxml.jackson.annotation`이다.
- DB는 `JdbcClient`로 SQL을 직접 쓴다. JPA와 Spring Data를 쓰지 않는다.
- AI 호출은 `com.anthropic:anthropic-java`를 쓴다. Spring AI를 쓰지 않는다.
- Lombok을 쓰지 않는다. 요청·응답 모양은 `record`로 만든다.
- 지금 시각은 `Instant.now()` 대신 주입받은 `Clock`에서 얻는다.
- 숫자 제한(글자 수, 기한, 횟수)은 코드에 적지 않고 `application.yml` + `@ConfigurationProperties`로 읽는다. `.properties` 설정 파일은 쓰지 않는다.
- 응답은 감싸지 않는다. 오류 응답은 RFC 9457 `ProblemDetail`이고, 한국어 문장은 `detail`에 넣는다.
- 예상한 오류는 `ApiException(상태, 문장)`으로 던지고 `@RestControllerAdvice` 하나가 바꾼다. 스프링이 만든 오류도 `detail`을 한국어 문장으로 바꾼다. 필터(429, 64KB 초과)와 `/error`는 같은 모양을 직접 쓴다.
- DB가 걸린 테스트는 Testcontainers로 실제 Postgres에 붙인다. AI 호출만 가짜로 바꾼다. 테스트 이름은 `@DisplayName`에 한국어 문장으로 적는다.

# 함정
AI가 같은 실수를 두 번 하면 여기에 한 줄 더한다.

- 지시문(`src/main/resources/prompts/interpret-prompt.md`)은 바꿀 문장을 먼저 보여 주고 승인받는다. 조건은 한 줄로, 한 번에 하나만 더한다.
- 한 사람이 쓴 글과 고른 관계는 어떤 API 응답에도 넣지 않는다 (R-20, R-24).
- 로그와 오류 추적에는 글, 별칭, 한 줄, 관계, 의견, 요청 본문, `e.getMessage()`를 남기지 않는다. 남겨도 되는 것은 `docs/05-conventions.md` 6장의 목록뿐이다 (R-22).
- 화면(`src/main/resources/static/index.js`)은 정상 응답의 최상위 칸과 오류 응답의 `detail`을 바로 읽는다. 응답 모양을 바꾸면 화면이 깨진다.
- 한 번 적용한 Flyway 파일은 고치지 않는다. 새 `V{번호}__{설명}.sql`을 만든다.
- 리뷰 지적은 등급과 상관없이 모두 추천과 함께 사용자에게 보인다.
- 셸 명령에 `.env`라는 글자가 들어가면(`.env.example` 제외) 훅이 막는다. 문서를 고칠 때는 파일 편집 도구를 쓴다.
