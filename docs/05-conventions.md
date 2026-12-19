# 그랬구나 개발 규칙

- 문서 상태: 초안 (2026-12-16). 대조 검토를 한 번 거쳤습니다.
- 함께 보는 문서: [기술 설계서](03-tech-design.md), [작업 목록](04-tasks.md)
- 이 문서는 "어떻게 짜나"를 정합니다. 무엇을 만드는지는 기획서, 명세서, 설계서를 따릅니다.
- 스킬을 타지 않아도 늘 지켜야 할 것만 `CLAUDE.md`에 옮기고, 나머지는 이 문서에 둡니다.
- 버전과 라이브러리 이름은 2026-12-16에 공식 문서로 확인했습니다.

## 1. 버전과 도구

| 자리 | 선택 | 비고 |
|---|---|---|
| 자바 | 25 (LTS) | Gradle toolchain으로 25를 고정합니다. |
| 스프링 부트 | 4.2.0 | 2026-12 기준 최신 GA입니다. |
| 빌드 | Gradle, Kotlin DSL | 프로젝트는 스프링 이니셜라이저로 만들었습니다 (2026-12-16, Gradle 9.9.4). |
| 웹 | `spring-boot-starter-webmvc`, 입력 확인 `spring-boot-starter-validation` | 부트 4에서 `starter-web`의 이름이 바뀌었습니다. |
| DB | PostgreSQL | |
| DB 접근 | `JdbcClient` (`spring-boot-starter-jdbc`) | 테이블이 다섯 개이고 서로 관계가 없으며, 상태 변경이 조건 붙은 UPDATE라 SQL을 직접 보고 검토하는 쪽이 쉽습니다. JPA와 Spring Data JDBC는 쓰지 않습니다. |
| 스키마 변경 | Flyway | `spring-boot-starter-flyway`와 `flyway-database-postgresql`이 함께 필요합니다. |
| 포매터 | Spotless + google-java-format (공백 2칸, 100자) | 공개 저장소에서 가장 많이 쓰고(2026-12-17 GitHub 빌드 파일 검색), 자바 25 지원이 공식 노트에 있어서 골랐습니다. palantir, spring-javaformat과 비교했습니다. |
| 테스트 | JUnit Jupiter(부트가 정한 버전), AssertJ, Testcontainers 2.x(`testcontainers-postgresql`), `spring-boot-testcontainers` | 테스트 스타터는 `spring-boot-starter-webmvc-test`처럼 기술별로 나뉘어 있습니다. |
| AI 호출 | Anthropic 공식 자바 SDK `com.anthropic:anthropic-java` | Spring AI는 쓰지 않습니다. |

라이브러리 버전은 `build.gradle.kts` 한 곳에서만 정합니다.

## 2. 프로젝트 구조

기본 패키지는 `com.guna`입니다. 기능별로 나누고, 기능 안에서 역할별 클래스를 둡니다.

```
com.guna
├── session      세션 만들기, 조회, B 글 받기, 다시 시도 (A-01~A-04), 멈춘 생성 복구 (설계서 5.4)
├── interpret    AI 호출, 지시문 읽기, 결과 처리, 생성 실행기 (설계서 5), 예시 결과 모드 (설계서 9)
├── feedback     "맞아요 / 달라요" (A-05)
├── ops          상태 확인 (A-06), 요청 제한, 하루 상한, 접속 기록, 삭제 작업, 하루 집계
└── common       오류 응답, 설정 값, 화면 주소 연결
```

- 클래스 이름은 `SessionController`, `SessionService`, `SessionRepository`처럼 기능 이름 + 역할입니다.
- 요청과 응답 모양은 `record`로 만들고 `CreateSessionRequest`, `SessionResponse`처럼 이름 붙입니다.
- 다른 기능의 `Repository`를 직접 부르지 않습니다. 그 기능의 `Service`를 거칩니다.
  - 예외: `ops`의 삭제 작업, 하루 상한, 하루 집계는 다른 기능의 테이블에 직접 SQL을 씁니다. 어느 테이블을 건드리는지 클래스 주석에 적습니다.
- 지시문은 `src/main/resources/prompts/interpret-prompt.md`, 화면 파일은 `src/main/resources/static/`에 둡니다.

저장소 맨 위에는 다음을 둡니다.

| 파일 | 용도 |
|---|---|
| `CLAUDE.md` | AI 규칙 (짧게) |
| `README.md` | 소개와 실행 방법 |
| `compose.yaml` | 로컬 Postgres |
| `.env.example` | 환경 변수 이름만 (값 없음) |
| `.claude/settings.json` | AI가 읽지 못할 파일, 묻고 할 명령, 훅 연결 |
| `.claude/skills/` | 작업 시작(`start`)과 끝(`finish`)의 순서와 명령 |
| `.github/workflows/ci.yml` | CI |
| `.github/dependabot.yml` | Gradle 의존성과 Actions 버전 갱신 PR (주 1회) |
| `docs/` | 기획 문서, 작업 목록, 이 문서 |

## 3. 코드 스타일

- 의존성은 생성자로 받고 필드는 `final`로 둡니다. 필드에 `@Autowired`를 쓰지 않습니다.
- Lombok은 쓰지 않습니다.
- 숫자 제한(글자 수, 기한, 횟수, 상한)은 코드에 적지 않고 `application.yml`과 `@ConfigurationProperties`로 읽습니다.
- `Optional`은 메서드 반환에만 씁니다.
- 지금 시각은 `Instant.now()`로 바로 얻지 않고, 주입받은 `Clock`으로 얻습니다. 기한과 하루 경계를 테스트하기 위해서입니다.
- 주석은 "왜 이렇게 했는지"만 적습니다. 규칙 번호(R-xx)가 있으면 함께 적습니다.

## 4. API

- 주소는 `/api/`로 시작하고 설계서 4장에 적힌 것만 씁니다.
- JSON 이름은 camelCase입니다 (`aName`, `bName`).
- 성공 응답은 설계서 4.2의 모양을 그대로 씁니다. 감싸는 껍데기(`{ "data": ... }`)를 두지 않습니다. 성공과 실패는 HTTP 상태 코드로 나눕니다.
- 응답 record의 칸은 항상 보내고, 값이 없으면 `null`입니다. 예외로 `mock`은 예시 결과 모드(local에서 키가 없을 때)에만 넣습니다.
- 시각을 API에 넣게 되면 ISO 8601 UTC(`2026-12-17T00:00:00Z`, `Instant`)로 보냅니다. 지금 API에는 시각 칸이 없습니다.
- 오류 응답은 항상 RFC 9457 `ProblemDetail`(`Content-Type: application/problem+json`)입니다. 한국어 문장은 `detail`에 넣고, 화면은 `detail`만 읽습니다.
  - 문장은 명세서 1.7과 S-11에서 가져옵니다.
  - 1.7에 따로 적지 않은 요청 오류(4xx)는 "요청을 처리하지 못했어요.", 서버 오류(5xx)는 "잠시 문제가 생겼어요. 잠시 뒤 다시 시도해주세요."를 씁니다.
- A-02 응답의 `error` 칸은 오류 응답이 아니라 정상 응답의 일부입니다. S-07의 두 문장만 씁니다.
- 본문이 없는 요청(A-04)에는 `@RequestBody`를 두지 않습니다.
- API 응답과 화면 파일은 모두 `Cache-Control: no-store`입니다. 글꼴 파일은 캐시해도 됩니다.

화면 주소는 다음과 같습니다 (설계서 4.1, T-13).

| 주소 | 주는 것 |
|---|---|
| `/privacy` | `privacy.html` |
| `/api/`로 시작하지 않는 그 밖의 GET (`/`, `/s/{id}`, `/s/{id}/` 포함) | `index.html` |
| 알 수 없는 `/api`, `/api/**`, `/fonts/**`, 점이 든 파일 주소(`/favicon.ico` 등) | `404` 오류 응답(`ProblemDetail`). `index.html`로 넘기지 않습니다. |

## 5. 오류 처리

- 예상한 오류는 `ApiException(상태 코드, 문장)` 하나로 던집니다. 스프링의 `ErrorResponseException`을 이어받습니다.
- 전역 처리기(`@RestControllerAdvice`) 하나가 컨트롤러에서 난 모든 예외를 `ProblemDetail`로 바꿉니다. 스프링이 만드는 알 수 없는 주소, 405, 깨진 JSON도 여기서 처리하고, 영어로 채워진 `detail`을 한국어 문장으로 바꿉니다.
- 전역 처리기가 잡지 못하는 곳은 따로 맞춥니다.
  - 필터(요청 제한 `429`, 본문 64KB 초과 `413`)는 같은 `ProblemDetail` 모양을 직접 씁니다. 스프링에는 JSON 본문 크기를 막는 설정이 없어서 64KB 제한은 필터로 만듭니다.
  - `/error`는 `ErrorController`를 직접 만들어 같은 모양으로 답하게 합니다. `server.error.whitelabel.enabled=false`로 둡니다.
- 예상하지 못한 오류는 `500`과 "잠시 문제가 생겼어요. 잠시 뒤 다시 시도해주세요."로 답합니다.
- `instance` 칸은 넣지 않습니다. 요청 주소에 세션 번호가 들어가기 때문입니다.

## 6. 로그

- 남기는 것: 세션 번호, 상태, 글 길이, 토큰 수, 걸린 시간, 예외 클래스 이름, 상태 코드, 형식 실패 이유와 칸 이름.
- 남기지 않는 것: 글, 별칭, 한 줄, 관계, 요청 본문, `e.getMessage()`(본문 일부가 섞일 수 있음).
- 주소의 세션 번호와 IP는 가려서 남기고, 보관은 90일 이하입니다 (R-22, R-23).
- 오류 추적 도구에도 본문을 보내지 않습니다.
- 예외 객체를 로거에 넘기지 않습니다. `log.error("...", e)`는 스택 추적 첫 줄에 메시지가 찍히므로, `e.getClass().getName()`만 남깁니다.

## 7. DB

- 테이블과 열 이름은 snake_case입니다. 테이블 이름은 설계서 3장을 그대로 씁니다 (`sessions`, `feedback`, `llm_calls`, `access_logs`, `daily_stats`).
- 시각 열은 `timestamptz`이고 UTC로 저장합니다. 하루 경계(R-51, `daily_stats.day`)만 `Asia/Seoul`로 계산합니다.
- SQL에 `now()`나 기한 숫자(`interval '7 days'`)를 쓰지 않습니다. 시각은 `Clock`에서, 기한은 설정 값으로 자바에서 계산해 넘깁니다.
- 늦게 끝난 생성을 걸러 내는 조건은 시각이 아니라 `generation` 정수로 비교합니다 (설계서 5.1).
- 기본 키는 `GENERATED ALWAYS AS IDENTITY`, 값이 정해진 칸은 `CHECK`입니다. 제약과 인덱스는 설계서 3.7을 따릅니다.
- 상태를 바꾸는 UPDATE는 한 문장으로 바로 커밋하고, 그 뒤에 생성 작업을 넘깁니다. AI 호출처럼 오래 걸리는 일은 트랜잭션 밖에서 합니다.
- Flyway 파일 이름은 `V{번호}__{설명}.sql`입니다 (예: `V1__create_tables.sql`).
- 한 번 적용한 Flyway 파일은 고치지 않습니다. 바꿀 것이 있으면 새 파일을 만듭니다.
- 마이그레이션은 배포 때 앱이 뜨면서 Flyway가 자동으로 적용합니다. 사람은 PR에서 `V*.sql`을 직접 읽고 합칩니다.
- 열을 지우거나 이름을 바꾸는 변경은 이전 코드에서도 돌아가도록 두 번에 나눠 합니다 (설계서 11).

## 8. 테스트

- `./gradlew check`가 포맷 검사와 모든 테스트를 돌립니다. 이것이 "끝났다"의 기준이고, T-10부터 적용합니다.
- 입력 다듬기, 결과 처리 같은 규칙은 단위 테스트로 확인합니다.
- DB가 걸린 동작은 `@SpringBootTest`와 Testcontainers로 실제 PostgreSQL에 붙여 확인합니다. DB를 가짜로 바꾸지 않습니다. 로컬과 CI 모두 Docker가 필요합니다.
- AI 호출은 테스트에서 가짜로 바꿉니다. 실제 호출 시험(설계서 10의 지시문 시험)은 따로 돌리고 CI에서는 돌리지 않습니다.
- 테스트의 앱은 키 없이 뜹니다. `build.gradle.kts`가 `guna.ai.api-key`를 빈 값으로 고정하므로, 셸에 키가 있어도 테스트 결과가 같습니다. 그래서 테스트 안의 앱은 예시 결과 모드이고, 응답에 `mock`이 붙습니다. `GUNA_REAL_CALL=1`일 때만 도는 지시문 시험(`PromptSuiteTest`)은 예외로 셸의 키를 넣어 실제로 부릅니다.
- 테스트는 모두 같은 IP(127.0.0.1)에서 보내므로, `build.gradle.kts`가 요청 횟수 제한(`guna.rate-limit.requests`)도 크게 풉니다. 제한을 확인하는 테스트만 `@SpringBootTest(properties = ...)`로 다시 낮춥니다. 하루 상한(`guna.generation.daily-cap`)도 같은 이유로 크게 풉니다. 시계를 고정한 테스트는 모든 호출 기록을 "오늘"로 세기 때문입니다.
- 모든 API에 공통으로 확인하는 것이 네 가지 있습니다.
  1. 오류 응답 모양: 알 수 없는 주소 404, 405, 깨진 JSON, 64KB 초과, 429가 모두 `ProblemDetail`이고 `detail`이 한국어 문장이다.
  2. 어떤 응답에도 `text`(글)와 `relation`(관계)이 없다 (R-20, R-24).
  3. `view_until`이 지난 세션은 모든 세션 API에서 `404`다 (R-44, R-48).
  4. 응답에 설계서 4.3의 헤더가 붙는다 (HSTS와 T-58 전의 CSP 전체는 빼고).
- JSON 칸 이름(`aName` 등)이 그대로 나가는지 확인하는 테스트를 하나 둡니다.
- 테스트 이름은 `@DisplayName`에 한국어로 적습니다 (예: "B가 동시에 두 번 보내도 생성은 한 번만 시작한다").

## 9. 작업 흐름

| 단계 | 규칙 |
|---|---|
| 작업 단위 | 작업 목록의 T-번호 하나 = 이슈 하나 = PR 하나입니다. 문서만 고쳐도 모든 PR이 T-번호와 이슈를 답니다. 예외는 Dependabot이 여는 의존성 갱신 PR입니다 |
| 작업 고르기 | 작업 목록에서 ✅가 없고, 운영자 작업이 아니고, 이름 뒤 괄호의 조건(먼저 끝나야 할 작업, 정해져야 할 D-번호)이 채워진 작업에서 고릅니다 |
| 새 작업 | 작업 목록에 없는 일은 알맞은 단계에서 비어 있는 번호로 작업 목록에 줄을 더해 새 T-번호를 받습니다. 닫힌 이슈가 쓴 번호는 다시 쓰지 않으니 이슈 목록에서도 확인합니다. 줄은 지금 작업하는 브랜치에서 더하고(`main`에서는 고치지 않음), 이슈는 그 작업을 시작할 때 엽니다 |
| 작업 중에 찾은 일 | 지금 작업 때문에 생긴 것(이 변경으로 틀려진 문서 등)은 같은 PR에서 고칩니다. 상관없는 일은 고치지 않고 적어 둡니다. 할 일이 분명하면 새 작업(위 칸)으로, 정할 것이 남았으면 기획서 11장에 새 D-번호로 적습니다. 알게 된 함정이나 제약은 그것을 다루는 문서(설계서, 이 문서)에 적습니다 |
| 이슈 | 제목은 `[종류] T-번호 작업 이름`(예: `[feat] T-21 세션 만들기`)이고 종류 라벨을 하나 붙입니다. 본문은 양식(`.github/ISSUE_TEMPLATE/task.yml`)의 작업, 배경, 할 일 세 칸입니다. 완료 조건과 관련 문서는 작업 목록에만 둡니다. 같은 T-번호의 열린 이슈가 있으면 그것을 씁니다. 닫힌 이슈만 있으면 끝난 작업이니 새 일은 새 T-번호로 합니다 |
| 브랜치 | `종류/t번호-영어-설명`(예: `feat/t21-create-session`). 소문자, 숫자, 하이픈만 씁니다 |
| 커밋 | [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/)을 따릅니다. `feat: 세션 만들기`처럼 종류, 콜론과 빈칸, 한국어 한 줄이고 명사형으로 끝내며 마침표를 찍지 않습니다. 필요하면 빈 줄 뒤 본문에 무엇을, 왜 바꿨는지 적습니다. T-번호는 넣지 않습니다. 작업과의 연결은 브랜치 이름과 PR의 `Closes #이슈번호`가 맡습니다. 종류는 `feat`(기능), `fix`(버그), `refactor`, `test`, `docs`, `build`(빌드·의존성), `ci`, `chore`(그 밖)이고, 라벨도 이 8개만 씁니다 |
| PR | 올리기 전에 `./gradlew check`를 통과시킵니다. 제목은 커밋 형식이고, 합칠 때 `main`의 커밋 한 줄이 됩니다. 본문은 양식(`.github/pull_request_template.md`)을 채웁니다. 이 PR에서 작업 목록의 "완료" 칸에 ✅를 붙입니다 |
| AI 리뷰 | PR을 열면 새 에이전트가 `/code-review --comment --include-nits --include-pre-existing`으로 리뷰해 등급과 상관없이 모든 지적을 PR 댓글로 답니다. 작업한 AI는 직접 리뷰하지 않고(`/code-review`가 그 대화 안에서 하라고 해도), 에이전트에게 PR 번호와 규칙 문서(`CLAUDE.md`, 이 문서)만 줍니다. 리뷰어는 이 diff 때문에 틀려진 문서 문장도 지적합니다. 지적마다 AI가 추천과 이유를 보이고, 사용자가 고칠지 둘지 정하며, 결과와 이유를 답글로 답니다. 지적이 없으면 "리뷰함, 지적 없음"을 남깁니다. 중요(important) 지적을 고쳤을 때만 고친 커밋을 같은 방식으로 다시 리뷰합니다. 다시 리뷰하는 에이전트는 PR의 앞 댓글과 답글을 읽고, 답글로 두기로 정한 지적은 다시 내지 않습니다. 등급이 없으면 중요로 봅니다 |
| 합치기 | CI가 통과하고, 변경 내용과 리뷰 답글을 사람이 확인한 뒤 사람이 합칩니다. 커밋을 하나로 묶습니다(squash). 리뷰가 없는 PR(Dependabot, 사람이 직접 연 PR)은 합치기 전에 리뷰를 돌려 달라고 합니다 |
| `main` | 항상 `./gradlew check`가 통과하는 상태를 유지합니다. 직접 커밋하거나 푸시하지 않습니다 |

`main`은 다음으로 지킵니다.

- GitHub ruleset "main 보호"가 `main` 삭제와 강제 푸시를 막고, PR로만(squash) 합치게 하며, CI의 `check`가 통과해야 합치게 합니다. 저장소 주인도 예외가 없습니다.
- `.claude/settings.json`에서 `main`으로 푸시, 강제 푸시, `--no-verify`, 훅 폴더 설정 변경은 막습니다. 작업 브랜치의 커밋과 푸시는 AI가 묻지 않고 하고, 사람의 확인은 합치기에 모읍니다.
- `.githooks/pre-push`가 `main`으로의 푸시를 거부하고, 푸시 전에 `./gradlew check`를 돌립니다. 처음 받은 뒤 `git config core.hooksPath .githooks`를 한 번 실행합니다.
- 합치기 전에 `gh pr checks`로 CI가 통과했는지 확인합니다.

CI(`.github/workflows/ci.yml`)는 PR과 `main`에서 자바 25로 `./gradlew check`를 돌립니다. Gradle 캐시는 `main`에서만 저장되고 PR은 그것을 읽으므로, `main` 실행을 빼지 않고 중간에 취소하지도 않습니다. 실패하면 `build/reports/`를 결과물로 올립니다. Gradle 배포판은 `gradle-wrapper.properties`의 체크섬으로 확인하므로, Gradle을 올릴 때는 `./gradlew wrapper --gradle-version <버전> --gradle-distribution-sha256-sum <값>`으로 체크섬도 같이 바꿉니다. CD는 서버를 정한 뒤(D-2) 배포 작업에서 붙입니다. 그때부터 `main`에 합치는 것이 곧 배포입니다.

작업의 시작과 끝은 `.claude/skills/`의 `start`, `finish` 스킬이 진행합니다. 작업 규칙은 이 장에 두고, 스킬에는 순서와 명령만 둡니다. `CLAUDE.md`에는 스킬을 타지 않아도 늘 지켜야 할 것만 옮깁니다.

작업 규칙(이 장, 스킬, `CLAUDE.md`의 규칙)은 같은 불편을 실제로 두 번 겪었을 때만 고칩니다. 처음 겪은 불편이나 생길 것 같은 경우는 12장에 한 줄로 적어 두고, 기능 작업 몇 개를 끝낸 뒤 모아서 봅니다. 꼭 지켜야 하는 규칙은 문장을 늘리기보다 훅이나 CI 같은 장치로 옮깁니다.

세션을 잇는 문서는 따로 두지 않습니다. 남은 작업은 작업 목록, 진행 중인 작업은 열린 이슈와 PR, 정할 것은 기획서 D 목록, 한 일의 기록은 커밋 메시지와 PR 본문에 있습니다.

## 10. 로컬 실행

- 로컬 DB는 `compose.yaml`의 Postgres로 띄웁니다.
- 실행은 `./gradlew bootRun`입니다.
- 로컬 DB 버전을 바꾸면 컨테이너가 뜨지 않습니다. 그때는 `docker compose down -v`로 지우고 다시 띄웁니다 (로컬 데이터가 모두 지워짐).
- 프로필은 `local`, `prod` 두 개입니다.
- 환경 변수는 `application.yml`에서 `${...}`로 이어 줍니다. 필요한 이름은 `.env.example`에 적습니다.
- 실제 AI를 부르려면 사용자가 키를 넣은 `.env`를 셸로 불러온 뒤(`set -a; source .env; set +a`) 실행합니다. 스프링은 이 파일을 저절로 읽지 않습니다 (설계서 9).
- `/api/health`는 액추에이터가 아니라 `ops`의 컨트롤러로 만듭니다. DB에 `SELECT 1`이 되면 `200 { "ok": true }`, 안 되면 `503` 오류 응답입니다. Anthropic은 부르지 않습니다.

## 11. AI 협업 규칙

- 한 번에 작업 하나만 맡깁니다.
- 새 의존성 추가와 `build.gradle.kts` 수정은 먼저 묻게 합니다.
- 테스트를 지우거나 건너뛰게 하지 않습니다.
- `.env`는 AI가 읽거나 고치지 못하게 `.claude/settings.json`에서 막습니다. 셸 명령은 `.claude/hooks/block-env.sh`가 막는데, 명령 글자에 `.env`가 들어가기만 해도 막습니다. 문서에 `.env`를 적을 때는 파일 편집 도구를 씁니다.
- AI가 자바 파일을 고치거나 만들면 `.claude/hooks/format-java.sh`가 그 파일 하나만 Spotless로 포맷을 맞춥니다. 문법이 깨져 맞추지 못하면 AI에게 알립니다.
- `.claude/settings.json`, 훅 파일, `build.gradle.kts`는 AI가 고치기 전에 묻게 되어 있습니다.
- AI는 운영 DB 접속 정보를 갖지 않고, 운영 DB에 직접 명령을 보내지 않습니다. 배포를 되돌리는 일은 사람이 합니다.
- `prompts/interpret-prompt.md`는 사람이 바꿀 문장을 승인한 뒤에만 고칩니다. 고친 뒤 지시문 시험(T-35)을 돌립니다.
- 사용자 글을 AI 코딩 도구 대화에 붙여 넣지 않습니다.
- AI가 같은 실수를 두 번 하면 `CLAUDE.md`의 "함정"에 한 줄 더합니다.

## 12. 미정 규칙

아직 정하지 않은 규칙과, 작업 규칙에서 한 번 겪은 불편을 적습니다. 같은 일을 다시 겪으면 맞는 장을 고치고 여기서 지웁니다.

- 패키지 안이 커졌을 때 하위 패키지로 나눌 기준
