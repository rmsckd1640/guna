# 그랬구나 기술 설계서

- 문서 상태: 초안 (2026-12-16)
- 함께 보는 문서: [기획서](01-prd.md), [기능 명세서](02-functional-spec.md), [작업 목록](04-tasks.md)
- 이 문서는 기능 명세서의 규칙(R-번호)을 어떻게 구현할지 정합니다.
- 서버 기술은 스프링 부트와 자바로 확정했습니다 (기획서 D-1). 버전과 라이브러리 이름은 [개발 규칙](05-conventions.md) 1장에 있습니다.

## 1. 전체 구조

```mermaid
%%{init: {"flowchart": {"nodeSpacing": 70, "rankSpacing": 70, "padding": 20}}}%%
flowchart TB
    browser["사용자 브라우저"]
    subgraph server["스프링 부트 서버 1대 (상시 실행)"]
        screens["화면 파일"]
        api["API"]
        jobs["예약 작업"]
        worker["답 만들기 (비동기)"]
    end
    db[("Postgres")]
    ai["Anthropic API"]
    browser -- HTTPS --> screens
    browser -- HTTPS --> api
    api -- 작업 넘김 --> worker
    api --> db
    jobs --> db
    worker --> db
    worker --> ai
    style server fill:none
```

- 상자마다 자세한 내용은 3장(테이블), 4장(화면 주소와 API), 5장(답 만들기), 6장(예약 작업)에 있습니다.
- 접속 기록(3.4)은 화면 첫 접속과 보내는 API 요청에서 남깁니다 (상태 조회·health 제외).
- 바깥: 오류 추적 도구, 외부 상태 확인, Anthropic 월 한도 설정
- 개발: GitHub (main + 짧은 브랜치) → Actions (빌드·테스트) → 호스팅 자동 배포

- 세션의 모든 상태는 DB에 있습니다. 서버 메모리에는 요청 횟수 제한의 카운터와 진행 중인 답 만들기 작업만 둡니다. 서버가 재시작되면 둘 다 사라져도 괜찮습니다. 카운터는 처음부터 다시 세고, 끊긴 작업은 세션이 `generating`으로 남아 멈춘 생성 복구(5.4)가 `error`로 바꿉니다. 꺼질 때는 도는 작업을 30초까지 기다립니다 (5.4).
- local에서 API 키가 없으면 답 만들기는 Anthropic을 부르지 않고 예시 결과를 줍니다 (9장).
- 화면은 지금의 `index.html`, `privacy.html`을 그대로 쓰고 스프링이 정적 파일로 내려줍니다. 기능 명세서 5번의 화면 쪽 차이만 고칩니다.
- 두 화면은 글꼴(Pretendard 1.3.9)을 외부 CDN이 아니라 우리 서버의 `/fonts/pretendard-1.3.9/`에서 불러옵니다 (D-9).

### 한 세션의 흐름

A가 쓰고, B가 쓰고, 답이 나오기까지입니다. 화면은 2~3초마다 상태를 다시 읽습니다(A-02). 자세한 처리는 4장(API)과 5장(답 만들기)에 있습니다.

```mermaid
sequenceDiagram
    autonumber
    actor A as A의 브라우저
    actor B as B의 브라우저
    participant S as 서버
    participant W as 생성 작업
    participant D as DB
    participant AI as Anthropic

    A->>S: A-01 A의 글
    S->>D: 세션 만들기 (waiting)
    S-->>A: 세션 번호
    Note over A,B: A가 링크를 B에게 전함 (서비스 밖)
    B->>S: A-03 B의 글
    S->>D: waiting이면 generating으로, generation +1 (한 문장, 바로 커밋)
    S->>W: 작업 넘김 (generation)
    S-->>B: generating
    alt 두 글 중 하나라도 공백을 뺀 글자가 10자 미만 (R-67)
        W->>D: generation이 같을 때만 done(insufficient) 저장, llm_calls 없음
    else 하루 상한에 닿음 (R-51)
        W->>D: generation이 같을 때만 error(capacity) 저장, llm_calls 없음
    else 그 밖
        W->>AI: 지시문 + 두 글 (트랜잭션 밖)
        AI-->>W: 정해진 형식의 답
        W->>D: llm_calls 한 줄 (부르면 늘)
        opt 칸 안에 괄호·태그가 섞이는 등 형식이 깨졌고 시작한 지 2분 안 (5.3)
            Note over W: 하루 상한에 닿았으면 부르지 않고 error(capacity)
            W->>AI: 한 번 더 부름
            AI-->>W: 답
            W->>D: llm_calls 한 줄
        end
        W->>D: generation이 같을 때만 done 또는 error 저장
    end
    A->>S: A-02 상태 조회 (2~3초마다)
    S-->>A: 결과 (글은 넣지 않음)
    opt 결과가 정상이면
        A->>S: A-05 맞아요 / 달라요, A와 B 각자 (who)
    end
    opt error이면
        A->>S: A-04 다시 시도, A나 B 누구든 (generating, generation +1)
    end
    Note over W,D: 복구 작업이 오래 멈춘 generating을 error로 바꿈
```

- 복구 작업이 도는 주기와 멈췄다고 보는 시간은 5.4에 있습니다.

## 2. 기술 선택

| 자리 | 선택 | 상태 |
|---|---|---|
| 서버 | 스프링 부트, 자바 | 확정 (D-1) |
| DB | Postgres | 가정 (D-3). 업체 미정 |
| DB 접근 | `JdbcClient` | 초안 ([개발 규칙](05-conventions.md) 1). 상태 변경은 조건이 붙은 UPDATE 한 문장으로 해야 함 (4.2) |
| 스키마 변경 관리 | Flyway | 확정 ([개발 규칙](05-conventions.md) 1) |
| AI 호출 | Anthropic 공식 자바 SDK | 구조화 출력, 재시도, 시간 제한은 공식 문서로 확인함 (5.2, 5.3) |
| 화면 | 지금의 HTML. 구조는 그대로 두고 문구와 글꼴 위치만 고칩니다 (작업 목록 M5). | 확정. 글꼴 파일은 서버에 둡니다 (D-9) |
| 호스팅 | 상시 서버를 주는 곳 | 미정 (D-2) |
| 오류 추적 | Sentry | 가정 (D-17) |
| 저장소와 CI | GitHub, GitHub Actions | 확정 (`guna` 저장소) |

## 3. 데이터

테이블 사이의 관계입니다. 칸 전체는 3.1~3.5의 표에 있고, 그림에는 기본 키, 다른 테이블을 가리키는 칸, 흐름을 이해하는 데 필요한 칸만 적었습니다. 점선은 외래 키를 걸지 않은 관계입니다 (3.2).

```mermaid
erDiagram
    sessions ||..o{ feedback : "session_id (사람마다 한 줄, 최대 2줄)"
    sessions ||..o{ llm_calls : "session_id (호출마다 한 줄)"
    sessions {
        text id PK "링크에 들어가는 번호"
        text state "waiting, generating, done, error"
        integer generation "생성을 시작할 때마다 +1"
        timestamptz expires_at "삭제 기한"
        timestamptz view_until "링크가 열리는 기한"
    }
    feedback {
        bigint id PK
        text session_id "UNIQUE (session_id, who)"
        text who "a, b"
    }
    llm_calls {
        bigint id PK
        text session_id
        text outcome "글 내용은 없음"
    }
    access_logs {
        bigint id PK
        timestamptz created_at "세션과 잇지 않음"
    }
    daily_stats {
        date day PK "세션과 잇지 않음. 세션이 지워져도 남음"
    }
```

### 3.1 sessions

| 열 | 형식 | 설명 |
|---|---|---|
| id | text, 기본 키 | 암호용 난수(`SecureRandom`) 12바이트를 base64url로 쓴 16자. 링크에 들어가고, 링크를 아는 사람은 결과를 볼 수 있으므로 추측할 수 없어야 합니다. |
| state | text | `waiting`, `generating`, `done`, `error` |
| a_name | text | A의 별칭. 비우면 `A` (R-03) |
| a_text | text | A의 글 |
| relation | text, 비어 있을 수 있음 | A가 고른 관계. `couple`, `family`, `friend`, `coworker`, `other` (R-07) |
| b_name | text, 비어 있을 수 있음 | B의 별칭 |
| b_text | text, 비어 있을 수 있음 | B의 글 |
| result_status | text, 비어 있을 수 있음 | `ok`, `insufficient` |
| a_feeling | text, 비어 있을 수 있음 | A의 마음 |
| b_feeling | text, 비어 있을 수 있음 | B의 마음 |
| suggestion | text, 비어 있을 수 있음 | 제안 |
| error_code | text, 비어 있을 수 있음 | `temporary`, `capacity` (S-07의 두 경우) |
| created_at | 시각 | 만든 때 |
| b_submitted_at | 시각, 비어 있을 수 있음 | B가 쓴 때 |
| generating_since | 시각, 비어 있을 수 있음 | 마지막으로 생성을 시작한 때. 멈춘 생성 복구(5.4)에 씁니다 (R-12) |
| generation | 정수, 기본 0 | 생성을 시작할 때마다 1 올립니다. 결과를 저장할 때 이 값이 같은지 봐서, 늦게 끝난 이전 작업의 결과를 버립니다 (5.1, R-13) |
| completed_at | 시각, 비어 있을 수 있음 | `done`이 된 때 |
| expires_at | 시각 | 삭제 기한. 만들 때 `created_at + 3일`, B가 쓰면 `created_at + 90일`로 바꿉니다. (R-40, R-41) 기간은 설정 값(`guna.session.wait-for-b`, `guna.session.keep`)이고 자바에서 계산해 넘깁니다. |
| view_until | 시각 | 링크가 열리는 기한. 만들 때 `created_at + 3일`, B가 쓰면 그때부터 7일, 답이 오면 그때부터 7일로 바꿉니다. (R-48) |

- AI가 준 "글 부족" 사유 문장은 저장하지 않습니다. 화면에서 쓰지 않기 때문입니다 (S-06).

### 3.2 feedback

| 열 | 형식 | 설명 |
|---|---|---|
| id | identity, 기본 키 | |
| session_id | text | 세션 번호. 외래 키는 걸지 않고, 세션을 지울 때 삭제 작업이 함께 지웁니다 (R-41). 삭제 요청 때 찾는 데도 씁니다 (R-45). |
| who | text | `a`, `b` |
| answer | text | `yes`, `no` |
| note | text | 덧붙인 한 줄. 최대 300자. 비어 있을 수 있음 |
| created_at | 시각 | 마지막으로 응답한 때. 다시 보내면 바뀝니다 (R-42). |

- `(session_id, who)`는 하나만 둡니다. "달라요"를 누른 뒤 한 줄을 보내면 같은 줄을 고칩니다.

### 3.3 llm_calls

글 내용은 넣지 않습니다 (R-22, R-70).

| 열 | 형식 | 설명 |
|---|---|---|
| id | identity, 기본 키 | |
| session_id | text | 외래 키를 걸지 않습니다. |
| model | text | 호출한 모델 이름 |
| prompt_version | text | 지시문 파일 내용의 SHA-256 앞 8자. 지시문을 고치면 바뀝니다. |
| input_tokens, output_tokens | 정수, 비어 있을 수 있음 | 응답을 받지 못한 호출(연결 오류 등)은 비워 둡니다. 0과 "모름"을 구분하기 위해서입니다. |
| cache_read_tokens, cache_write_tokens | 정수, 비어 있을 수 있음 | 위와 같습니다. |
| latency_ms | 정수 | 걸린 시간 |
| stop_reason | text, 비어 있을 수 있음 | 종료 사유. 응답을 받지 못했으면 비어 있음 |
| outcome | text | `ok`, `insufficient`, `refusal`, `format_error`, `error`. `format_error`는 5.3의 형식 실패(깨진 JSON, 정해진 값이 아닌 `status`, 빈 칸, 칸 안의 제어 문자, 칸 안의 괄호·태그)이고, `error`는 그 밖의 실패(응답을 받지 못함, 길이 초과 등)입니다. `format_error`는 V2에서 더했습니다. |
| created_at | 시각 | |

- 실제로 Anthropic을 부른 경우에만 한 줄을 남깁니다. 하루 상한에 걸려 부르지 않은 경우, 짧은 글(R-67), 예시 결과 모드(9장)는 남기지 않습니다.
- 다시 만들기(5.3)도 한 번 부른 것이므로 한 줄을 따로 남깁니다. 그래서 다시 만들기 전의 형식 실패도 셀 수 있습니다.
- `latency_ms`는 SDK의 재시도와 그 사이 대기를 포함한, 한 번 부르기의 전체 시간입니다.
- 기록을 남기지 못해도 답 저장은 막지 않습니다. 로그에 예외 클래스 이름만 남깁니다.

### 3.4 access_logs

처리방침 1번과 3번의 "접속 기록"입니다.

| 열 | 형식 | 설명 |
|---|---|---|
| id | identity, 기본 키 | |
| ip | text | |
| method, path | text | 요청 종류와 주소. 본문은 남기지 않습니다. 주소의 세션 번호는 `{id}`로 바꿔 저장합니다 (R-47). |
| status | 정수 | 응답 코드 |
| created_at | 시각 | |

- `/api/health`와 2~3초마다 오는 상태 확인(A-02)은 줄 수가 많아지므로 남기지 않습니다. 보내는 요청(A-01, A-03, A-04, A-05)과 화면 첫 접속(`/`, `/privacy`, `/s/{id}`)만 남깁니다. 보내는 요청은 요청 횟수 제한(7장)이 세는 요청과 같습니다.
- `AccessLogFilter`가 요청을 처리한 뒤, 응답 본문을 내보내기 전에 한 줄을 남깁니다. 그래서 손님이 응답을 받았을 때는 기록이 이미 들어가 있습니다. 응답 본문은 그동안 필터가 모아 둡니다. 요청 횟수 제한 필터와 본문 크기 필터보다 바깥에서 돌아, 막힌 요청(`429`, `413`)과 오류 응답도 응답 코드와 함께 남깁니다. 고르는 요청은 `Routes` 한 곳에 있고, 횟수 제한도 같은 목록을 씁니다. 기록에 실패해도 요청은 그대로 끝납니다.
- IP는 `request.getRemoteAddr()`만 읽고 `X-Forwarded-For`를 직접 읽지 않습니다. 프록시 뒤에서 실제 IP로 바꾸는 일은 부트 설정에 맡깁니다. 호스팅을 정할 때 `server.forward-headers-strategy: native`로 켜고, 호스팅 프록시의 주소 대역을 `server.tomcat.remoteip.internal-proxies`(또는 `trusted-proxies`)에 넣습니다. 그러면 Tomcat이 믿는 프록시가 붙인 값만 받아들여, 사용자가 넣은 가짜 헤더를 막습니다. `framework` 값은 헤더를 검사 없이 믿으므로 쓰지 않습니다 (D-2).
- 주소는 서블릿이 정리한 주소(`getServletPath()`)로 고릅니다. `;` 뒤 값을 떼고 `%xx`를 푼 주소라, 스프링이 컨트롤러를 고르는 주소와 같습니다. 원문 주소로 고르면 `/api/sessions;a=1`처럼 보내 기록을 피할 수 있습니다.

### 3.5 daily_stats

기획서 9번의 지표를 세기 위한 하루 집계입니다. 글 내용과 세션 번호는 넣지 않습니다. 세션이 지워져도 숫자는 남습니다.

| 열 | 설명 |
|---|---|
| day | 날짜 (한국 시간), 기본 키 |
| sessions_created | 만들어진 세션 수 |
| b_submitted | B까지 쓴 세션 수 |
| done_ok, done_insufficient | 정상 결과 수, 글 부족 수 |
| generation_errors | 오류로 끝난 호출 수. 답을 못 받은 호출(`error`)과 모양이 깨진 호출(`format_error`)입니다. 다시 만들어 결과가 나와도 첫 호출은 오류로 셉니다. 글 부족과 거절(`insufficient`, `refusal`)은 정상 동작이라 넣지 않습니다. |
| generations | 전체 호출 수 (다시 만들기 포함) |
| fb_yes, fb_no | 응답 수 |
| input_tokens, output_tokens | 토큰 합계 |
| cache_read_tokens, cache_write_tokens | 캐시 토큰 합계. 건당 비용을 계산하려면 네 가지 토큰 수가 모두 필요합니다. |
| model | 그날 가장 많이 부른 모델 이름. 비용을 계산할 때 단가를 찾는 데 씁니다. 모델을 바꾼 날의 비용은 `llm_calls`에서 직접 계산합니다. |
| rel_couple, rel_family, rel_friend, rel_coworker, rel_other, rel_none | 그날 만들어진 세션 수를 관계별로 센 값. 고르지 않은 것은 `rel_none`입니다. 관계 값이 다섯 개로 정해져 있어 칸으로 두고, 기간 합계를 `SUM`으로 바로 구합니다. 알릴 곳을 정할 때 씁니다 (D-11). |

- `generations`와 `generation_errors`는 실제로 Anthropic을 부른 횟수만 셉니다. 하루 상한에 걸려 부르지 않은 건은 넣지 않습니다.
- 날짜는 한국 시간입니다. 세션은 만든 때(`sessions_created`, 관계), B가 쓴 때(`b_submitted`), 답이 나온 때(`done_ok`, `done_insufficient`)로 각각 그날에 셉니다. 응답은 마지막으로 응답한 때로 셉니다.

### 3.6 백업과 연결

- 백업이 지운 글을 기한 뒤에도 갖고 있을 수 있습니다. 보관 기간을 확인해 줄이거나 처리방침에 적습니다 (D-3, D-8).
- 서버와 DB 사이의 연결은 TLS를 씁니다.
- HTTP로 온 요청은 HTTPS로 넘기고, HSTS 헤더를 붙입니다 (4.3).

### 3.7 제약과 인덱스

V1 스키마에 함께 넣습니다. 한 번 적용한 Flyway 파일은 고치지 않으므로 처음부터 넣습니다. 나중에 바꾼 것은 새 파일로 둡니다 (V2: `llm_calls.outcome`에 `format_error`).

- 자동 증가 기본 키는 `GENERATED ALWAYS AS IDENTITY`로 만듭니다. `serial`은 쓰지 않습니다.
- 값이 정해진 칸은 `CHECK (칸 IN (...))`로 막습니다. Postgres `enum` 타입은 값을 빼거나 바꾸기 번거로워서 쓰지 않습니다.
  - `sessions.state`, `sessions.relation`, `sessions.result_status`, `sessions.error_code`
  - `feedback.who`, `feedback.answer`
  - `llm_calls.outcome`
- `feedback (session_id, who)`에 UNIQUE를 겁니다. "같은 줄을 고친다"를 `INSERT ... ON CONFLICT (session_id, who) DO UPDATE`로 하는데, UNIQUE가 없으면 이 문장이 오류를 냅니다.
- 외래 키를 걸지 않아 인덱스가 저절로 생기지 않으므로, 삭제 작업과 조회에 쓰는 칸에 인덱스를 둡니다.
  - `sessions (expires_at)`: 삭제 작업(`Cleanup`)의 세션 삭제
  - `feedback (session_id)`는 UNIQUE가 대신합니다. `feedback (created_at)`: 삭제 작업의 90일 지난 응답 삭제
  - `llm_calls (session_id)`: 삭제 작업의 세션 삭제와 삭제 요청 조회. `llm_calls (created_at)`: 삭제 작업의 90일 지난 호출 기록 삭제와 하루 상한 세기
  - `access_logs (created_at)`: 삭제 작업의 90일 지난 접속 기록 삭제
  - `sessions (generating_since) WHERE state = 'generating'`: 멈춘 생성 복구(5.4). 생성 중인 줄만 담는 부분 인덱스입니다.
    복구 조회는 `state = 'generating'`을 SQL에 글자로 적습니다. `:state`처럼 값으로 넘기면 반복 실행 중에 이 인덱스를 쓰지 않을 수 있습니다.
- 기준은 "반복 작업이 한 칸으로 골라내는 조회"입니다. 지금 규모에서는 인덱스가 없어도 빠르지만, 같은 기준으로 처음부터 둡니다.
- 하루 집계는 세션을 만든 날, B가 쓴 날, 끝난 날처럼 여러 칸으로 세므로 인덱스 하나로 덮이지 않습니다. 표를 한 번 읽어 셉니다.

## 4. API

모든 응답은 JSON이고 캐시하지 않습니다. 오류 응답은 RFC 9457 `ProblemDetail`이고, 사용자에게 보여 줄 문장은 `detail`에 넣습니다. 모든 응답에 4.3의 헤더를 붙입니다. 세션 번호가 들어가는 모든 API는 세션이 없거나 `view_until`이 지났으면 `404`를 줍니다 (R-44, R-48). 요청 본문은 64KB까지 받고, 넘으면 `413`입니다.

- API는 `view_until`만 봅니다. `expires_at`은 삭제 작업만 봅니다.
- 서버 틀이 스스로 만드는 것을 포함해 모든 4xx, 5xx 응답은 공통 오류 처리기를 거쳐 `detail`이 한국어 문장인 `ProblemDetail`로 나갑니다. `index.html`이 `detail` 값을 그대로 화면에 보여 주기 때문입니다.

### 4.1 목록

| 번호 | 요청 | 하는 일 | 관련 |
|---|---|---|---|
| A-01 | `POST /api/sessions` | A의 글로 세션을 만듭니다. | F-01 |
| A-02 | `GET /api/sessions/{id}` | 상태와 결과를 줍니다. | F-02, F-05 |
| A-03 | `POST /api/sessions/{id}/b` | B의 글을 받고 답 만들기를 시작합니다. | F-03, F-04 |
| A-04 | `POST /api/sessions/{id}/retry` | 오류 상태에서 다시 만듭니다. | F-07 |
| A-05 | `POST /api/sessions/{id}/feedback` | "내 마음과 맞나요?" 응답을 저장합니다. | F-08 |
| A-06 | `GET /api/health` | 서버와 DB가 살아 있는지 알려 줍니다. | F-13 |

화면 주소: `GET /`, `GET /s/{id}`(둘 다 `index.html`), `GET /privacy`.

- 화면 파일은 `Cache-Control: no-store`로 보냅니다.
- `/fonts/` 아래 글꼴 파일은 `Cache-Control: max-age=31536000, public, immutable`(1년)로 보냅니다. 폴더 이름에 판 번호가 있어서, 글꼴을 바꾸면 주소가 바뀌고 브라우저가 새로 받습니다.
- `/s/{id}`와 `/privacy`가 아닌 화면 주소는 모두 `index.html`로 넘깁니다. `/`도 forward 없이 바로 줍니다. Tomcat은 forward가 끝나면 응답을 닫아, 접속 기록보다 응답이 먼저 나가기 때문입니다.
- `/api`와 `/api/` 아래 주소, `/fonts/` 아래 주소, 점이 든 파일 주소(`/favicon.ico` 등)는 화면 주소가 아니라서, 없으면 `404` 오류 응답을 줍니다.
- 끝에 `/`가 붙은 `/s/{id}/`도 `/s/{id}`와 같게 다룹니다.

### 4.2 상세

**A-01 `POST /api/sessions`**

- 요청: `{ "text": "...", "name": "...", "relation": "..." }` (`name`, `relation`은 선택)
- 처리: R-02, R-03, R-05로 다듬고 R-01로 확인합니다. `relation`은 R-07의 값이 아니면 비웁니다. 글을 확인한 뒤, 하루 상한에 닿았으면 받지 않고 `503`입니다 (R-52). `created_at`은 `Clock`에서 얻고, `expires_at`과 `view_until`은 자바에서 `created_at + 3일`로 계산해 넣습니다 (R-40).
- 응답: `201 { "id": "..." }`
- 오류: `400` 글이 비었거나 김, 또는 요청을 읽지 못함 / `413` 본문 64KB 초과 / `429` 횟수 제한 (R-50) / `503` 하루 상한 (R-52)
- 오류 문구는 기능 명세서 1.7과 S-11을 따릅니다. 다른 API도 같습니다.

**A-02 `GET /api/sessions/{id}`**

- 응답 `200`

```json
{
  "id": "...",
  "state": "waiting | generating | done | error",
  "aName": "A",
  "bName": "B 또는 null",
  "error": "state가 error일 때 사용자에게 보여 줄 문장. 그 밖에는 null",
  "result": "state가 done일 때 아래 둘 중 하나. 그 밖에는 null"
}
```

칸은 항상 보내고 값이 없으면 `null`입니다 ([개발 규칙](05-conventions.md) 4).

관계(`relation`)는 응답에 넣지 않습니다 (R-24).

```json
{ "status": "ok", "a": { "feeling": "..." }, "b": { "feeling": "..." }, "suggestion": "..." }
```

```json
{ "status": "insufficient", "a": null, "b": null, "suggestion": null }
```

- 글(`a_text`, `b_text`)은 어떤 경우에도 넣지 않습니다 (R-20).
- 오류: `404` 없는 세션이거나 `view_until`이 지남 (R-44, R-48)
- 프로토타입 응답에 있던 `mock`(예시 결과 모드 표시)은 예시 결과 모드일 때만 `"mock": true`로 넣고, 아니면 칸을 넣지 않습니다. 화면은 이 값이 참일 때 결과 위에 안내를 띄웁니다 (S-05).

**A-03 `POST /api/sessions/{id}/b`**

- 요청: `{ "text": "...", "name": "..." }`
- 처리
  1. R-02~R-05로 다듬고 확인합니다.
  2. 아래 한 문장으로 상태를 바꿉니다. 바뀐 줄이 있을 때만 돌려받은 `generation`으로 답 만들기를 시작합니다 (R-10).

```sql
UPDATE sessions
SET state = 'generating', b_name = :bName, b_text = :bText, b_submitted_at = :now,
    generating_since = :now, generation = generation + 1,
    expires_at = :expiresAt,
    view_until = :viewUntil
WHERE id = :id AND state = 'waiting' AND view_until > :now
RETURNING generation;
```

  - `:now`는 `Clock`에서 얻고, `:viewUntil`(`:now + 7일`)과 `:expiresAt`(만든 때 + 90일)은 설정 값으로 자바에서 만듭니다. 만든 때는 처음에 세션을 확인할 때 함께 읽습니다. 바뀌지 않는 값이라 먼저 읽어도 됩니다. SQL에 `now()`나 기한 숫자를 쓰지 않습니다. 테스트에서 `Clock`을 움직여 기한을 확인하기 위해서입니다.

  3. 답 만들기는 응답을 보낸 뒤 별도 작업으로 돌립니다 (5번).
- 응답: `200`, A-02와 같은 모양 (`state`는 `generating`)
- 오류: `400` 글 문제 또는 별칭이 A와 같음 (R-04) / `404` / `409` 이미 B가 씀 / `429`

**A-04 `POST /api/sessions/{id}/retry`**

- 처리: `state = 'error'`일 때만 `generating`으로 바꾸고 다시 만듭니다 (R-11). A-03과 같은 방식의 조건부 UPDATE로 `generating_since = :now`, `generation = generation + 1`, `error_code = NULL`을 넣고 `RETURNING generation`으로 받습니다. 조건은 `WHERE id = :id AND state = 'error' AND view_until > :now`입니다. 다시 시도해도 `view_until`은 늘리지 않습니다 (R-48, D-13).
- 응답: `200`, A-02와 같은 모양
- 오류: `404` / `409` 오류 상태가 아님 / `429`

**A-05 `POST /api/sessions/{id}/feedback`**

- 요청: `{ "who": "a | b", "answer": "yes | no", "note": "..." }` (`note`는 선택, 최대 300자)
- 처리: 세션이 `done`이고 결과가 `ok`이며 `view_until`이 지나지 않았을 때만 받습니다. `(session_id, who)`가 이미 있으면 고칩니다. 고칠 때 `created_at`도 지금으로 바꿔, 삭제 기한(R-42)을 마지막 응답부터 셉니다. 한 줄은 R-06대로 다듬고 300자에서 자릅니다.
- 오류 순서: `404` → `400` → `409`. A-03과 같습니다. 다만 본문이 JSON이 아니거나 칸의 형식이 틀리면(예: `answer`에 배열) 세션을 보기 전에 `400`이 납니다. A-03도 같습니다. `409`에는 1.7에 따로 문장이 없어 "요청을 처리하지 못했어요."를 씁니다. 화면은 실패를 알리지 않습니다 (S-05).
- 응답: `200 { "ok": true }`
- 오류: `400` 값이 틀림 / `404` / `409` 결과가 정상으로 나온 세션이 아님 / `429`
- 누가 보냈는지 서버가 확인할 방법은 없습니다. 로그인이 없기 때문이며(P-3), 화면이 글을 쓴 브라우저에서만 묻는 것으로 갈음합니다 (R-30).

**A-06 `GET /api/health`**

- DB에 간단한 조회를 한 번 해 보고 `200 { "ok": true }` 또는 `503`을 줍니다.
- Anthropic은 부르지 않습니다. 상태 확인이 비용을 만들면 안 됩니다.

### 4.3 응답 헤더

표에 따로 적지 않았으면 모든 응답(화면, API, 오류)에 붙입니다. Spring Security를 쓰지 않아 기본으로 붙지 않으므로 필터 하나로 붙입니다.

| 헤더 | 값 | 이유 |
|---|---|---|
| `Cache-Control` | `no-store` | 개인 결과가 브라우저와 중간 서버에 남지 않게 합니다. 글꼴 파일은 예외입니다. |
| `X-Content-Type-Options` | `nosniff` | 브라우저가 파일 종류를 멋대로 추측하지 않게 합니다. |
| `Content-Security-Policy` | `frame-ancestors 'self'` | 다른 사이트가 화면을 틀 안에 넣지 못하게 합니다. 처리방침이 같은 사이트의 틀(`<iframe src="/privacy">`)로 열리므로 `'none'`이 아니라 `'self'`입니다. |
| `Referrer-Policy` | `no-referrer` | 결과 링크는 아는 사람이면 누구나 여는 주소라, 다른 곳으로 주소가 새지 않게 합니다. |
| `X-Robots-Tag` | `noindex`. `/s/`와 `/api/` 응답에만 | 검색엔진이 결과 화면을 색인하지 않게 합니다. 처음 화면 `/`과 처리방침은 검색에 나와야 하므로 붙이지 않습니다. |
| `Strict-Transport-Security` | prod에서만. 처음에는 `max-age=86400`(하루) | 첫 접속부터 HTTPS만 쓰게 합니다. 한번 길게 걸면 되돌리기 어려워서, 도메인을 정하고(D-4) 문제가 없으면 늘립니다. `includeSubDomains`와 `preload`는 그때 정합니다. |

- `robots.txt`는 `/api/`만 막습니다. `/s/`를 막으면 검색엔진이 페이지를 열지 않아 `noindex`를 보지 못하고, 다른 곳에 링크가 걸리면 주소가 검색에 나올 수 있습니다 (Google 검색 센터 "noindex로 색인 차단" 문서).
- 스크립트 출처를 막는 CSP 전체(`default-src 'self'; base-uri 'none'; form-action 'self'`)는 화면의 인라인 스크립트·스타일을 빼야 켤 수 있어서, 화면을 고칠 때(T-58) 켭니다. 사용자 글과 AI 답을 화면에 넣는 곳이라 XSS를 막는 두 번째 방어선이 됩니다.

## 5. 답 만들기

### 5.1 흐름

1. A-03 또는 A-04가 상태를 `generating`으로 바꾼 뒤, 별도 실행기에 작업을 넘기고 바로 응답합니다.
   - 실행기는 부트의 빌더(`SimpleAsyncTaskExecutorBuilder`)로 만든 `answerExecutor`입니다. `spring.threads.virtual.enabled`로 가상 스레드를 켜서 작업마다 스레드 하나를 씁니다. 작업은 대부분 AI 답을 기다리는 시간이라 풀 크기를 정하지 않습니다. 동시에 도는 수는 요청 횟수 제한(R-50)이 줄이고, 하루 총량은 하루 상한(R-51)이 막습니다(동시에 돌면 몇 건 넘을 수 있음, 7장). 이 설정으로 웹 요청과 예약 작업도 가상 스레드로 돕니다.
   - `answerExecutor`가 있으면 부트는 `applicationTaskExecutor`를 만들지 않습니다. 나중에 `@Async`나 MVC 비동기를 쓰면 실행기를 따로 정해야 합니다.
   - 상태를 바꾸는 UPDATE는 트랜잭션으로 감싸지 않고 한 문장으로 바로 커밋한 뒤 작업을 넘깁니다. 커밋 전에 작업이 시작되면 바뀌기 전 상태를 읽을 수 있기 때문입니다.
   - AI 호출은 트랜잭션 밖에서 합니다. 호출이 길어도 DB 연결을 잡고 있지 않게 하기 위해서입니다.
2. 작업은 먼저 두 글의 길이를 봅니다. 하나라도 모든 공백을 뺀 글자가 10자 미만이면 AI를 부르지 않고 `done`(`insufficient`)로 끝냅니다 (R-67). 다음으로 하루 상한을 확인합니다 (R-51). 닿았으면 부르지 않고 `error`(`capacity`)로 끝냅니다. 형식이 깨져 다시 만들 때도 부르기 직전마다 다시 확인합니다.
3. Anthropic API를 부릅니다.
4. 부를 때마다(다시 만들기 포함) `llm_calls`에 한 줄을 남기고(3.3), 결과에 따라 세션을 고칩니다.

결과를 저장할 때도 조건을 붙입니다. 멈춘 생성 복구(5.4) 뒤에 다시 시도한 경우, 늦게 끝난 이전 작업이 새 결과를 덮어쓰면 안 되기 때문입니다 (R-13).

```sql
UPDATE sessions
SET state = 'done', result_status = :resultStatus, a_feeling = :aFeeling, b_feeling = :bFeeling,
    suggestion = :suggestion, completed_at = :now, view_until = :resultUntil
WHERE id = :id AND state = 'generating' AND generation = :generation AND view_until > :now;
```

- `:generation`에는 A-03·A-04가 돌려받은 값을 넣습니다. 바뀐 줄이 0개면 결과를 버립니다. `error`로 바꿀 때도 `state = 'generating' AND generation = :generation` 조건을 씁니다. 기한(`view_until`)은 보지 않습니다. 링크는 어차피 닫혀 있고, 멈춘 생성 복구(5.4)도 기한을 보지 않으므로 상태를 정리해 두는 쪽에 맞춥니다.
- `view_until > :now`는 이미 닫힌 링크가 늦게 온 답으로 다시 열리지 않게 합니다 (R-44, R-48). 기한 직전에 다시 시도하고 기한이 지난 뒤 답이 오면 그 답은 버립니다.
- `:resultUntil`은 `:now + guna.session.result-view`(7일)입니다. 분석 기간(`guna.session.analysis`)과 따로 바꿀 수 있게 설정을 나눕니다. 답이 늦게 와도 결과를 7일 볼 수 있게 기한을 다시 잡습니다 (R-48). `error`로 바꿀 때는 기한을 바꾸지 않습니다.
- 화면 문장에 3일(S-02 "3일 안에 B가 쓰지 않으면 지워져요.")과 7일(S-05 "이 링크는 7일 뒤 닫혀요.")이 글자로 적혀 있습니다. `guna.session.wait-for-b`나 `result-view`를 바꾸면 화면 문장도 같이 고칩니다.
- 시각을 같은지 비교하지 않고 정수를 비교합니다. 자바와 Postgres의 시각 정밀도가 달라 생기는 문제를 피하기 위해서입니다.

### 5.2 호출 내용

프로토타입에서 옮긴 값을 아래에 적습니다.

- 모델: 환경 변수 `MODEL` (지금 기본값 `claude-sonnet-5-5`를 가정합니다, D-18)
- 지시문: `interpret-prompt.md` 전체를 시스템 지시문으로 넣고 캐시 표시를 붙입니다.
- 사용자 메시지: 두 사람의 이름과, `<a_statement>`·`<b_statement>` 태그로 감싼 두 글. 아래 틀을 그대로 씁니다 (프로토타입에서 옮김). 관계를 골랐으면 이름 아래에 한 줄을 더하는데, 그 문구와 지시문 쪽 설명은 정하지 않았습니다 (D-19).

```
A의 이름: {A의 이름}
B의 이름: {B의 이름}

<a_statement>
{A의 글}
</a_statement>

<b_statement>
{B의 글}
</b_statement>
```

- 출력: 정해진 JSON 형식 (`status`, `message`, `a_feeling`, `b_feeling`, `suggestion`). `status`는 `ok` 또는 `insufficient`입니다. 다섯 칸 모두 필수이고, `insufficient`일 때 `a_feeling`, `b_feeling`, `suggestion`은 빈 문자열입니다. 두 사람의 마음은 안쪽 칸 없이 둡니다. `"b": {"feeling": ...}` 모양일 때 B의 마음 끝에 `</b>`, `}` 같은 글자가 붙는 형식 실패가 많았습니다 (T-35). 자바 쪽 형식은 지시문의 문장이 아니라 이 정의를 기준으로 삼습니다.
- 출력 형식은 structured outputs(`output_config.format`, JSON 스키마)로 강제합니다. 자바 SDK의 `outputConfig(결과 record.class)`로 record에서 스키마를 만듭니다. 형식이 보장되므로 직접 해석하는 코드를 두지 않습니다.
  - 스키마는 매번 똑같이 보냅니다. 바꾸면 프롬프트 캐시가 무효가 되고, 새 스키마의 첫 요청은 느립니다.
  - `status` 값의 대소문자는 보장되지 않으므로 대소문자를 무시하고 비교합니다.
  - 형식 변환에 실패한 예외의 메시지에는 AI 답 원문이 들어갑니다. 로그와 오류 추적 도구로 보내지 않습니다 (8장).
- 클라이언트는 `AnthropicOkHttpClient.fromEnv()`를 쓰지 않고 API 키를 직접 넣어 만듭니다. `fromEnv()`는 키가 없어도 다른 인증 정보를 찾아 실제로 호출할 수 있어서, "키가 없으면 예시 결과"(9장)가 깨지기 때문입니다. 클라이언트는 앱에 하나만 둡니다.
- 그 밖의 값도 프로토타입 값을 그대로 옮깁니다. `max_tokens`는 `16000`, `effort`는 `medium`입니다. `effort`와 structured outputs는 둘 다 `output_config`에 들어가고, 자바에서는 `StructuredOutputConfig.builder().effort(...).format(결과 record.class)`로 함께 넣습니다 (SDK 3.24.0). 공식 문서는 `max_tokens`가 클 때 스트리밍을 권하지만, 실제로 재 보니 4~8초에 끝나므로 스트리밍 없이 부릅니다 (아래 측정).
- 측정 (T-30, 2026-12-17, `claude-sonnet-5-5`, 지어낸 사례 3건): 걸린 시간 3.9~7.6초, 출력 395~869토큰. 지시문과 스키마 1597토큰이 두 번째 호출부터 캐시에서 읽혔습니다. 긴 글 1건에서 칸 안에 `','b':null}</br> I need to correct this.` 같은 글자가 섞였습니다. structured outputs는 칸이 있는지만 보장하고 칸 안의 내용은 보장하지 않습니다. 처리는 5.3에 적습니다.

### 5.3 결과 처리

| 경우 | 세션 | 화면 |
|---|---|---|
| 정상, `status`가 `ok` | `done`, `result_status = ok`, 답 저장 | S-05 |
| 정상, `status`가 `insufficient` | `done`, `result_status = insufficient` | S-06 |
| 종료 사유가 거절(`refusal`) | `done`, `result_status = insufficient` | S-06 |
| 종료 사유가 길이 초과(`max_tokens`) | `error`, `temporary` | S-07 |
| 형식 변환 실패, 또는 `status`가 `ok`·`insufficient`가 아님 | `error`, `temporary`. 예외 메시지에 답 원문이 있으므로 로그에 남기지 않습니다. | S-07 |
| 연결 오류, 시간 초과, 서버 쪽 오류, 요청 몰림 | `error`, `temporary` | S-07 |
| 지출 한도에 닿음, 인증 실패, 그 밖의 `4xx` | `error`, `capacity`. 오류 추적 도구로 운영자에게 알립니다. 도구를 정하기 전(D-17)에는 경고 로그만 남깁니다. | S-07 |
| 하루 상한에 닿아 부르지 않음 (5.1의 2번) | `error`, `capacity`. `llm_calls`에 남기지 않습니다. | S-07 |
| 글이 짧아 부르지 않음 (5.1의 2번, R-67) | `done`, `result_status = insufficient`. `llm_calls`에 남기지 않습니다. 10자는 `guna.answer.min-text`입니다. | S-06 |
| 그 밖의 종료 사유, 예상하지 못한 예외 | `error`, `temporary` | S-07 |

- 응답을 읽기 전에 종료 사유를 먼저 확인합니다.
- `a_feeling`, `b_feeling`, `suggestion`에 `{`, `}`, `<`, `>` 중 하나가 있으면 형식 변환 실패로 봅니다 (5.2의 측정). 줄바꿈과 탭을 뺀 제어 문자(널 문자 등)가 있어도 형식 실패입니다. 널 문자는 Postgres text에 넣을 수 없어, 지시문 시험(T-35)에서 저장이 실패했습니다. 내용은 자르거나 고쳐서 쓰지 않습니다. 칸 앞뒤의 공백과 줄바꿈만 저장할 때 지웁니다. 영어가 섞였는지는 보지 않습니다. 별칭이 영어일 수 있기 때문입니다.
- 형식 실패 로그에는 이유(`json`, `status`, `blank`, `control`, `bracket`)와 걸린 칸 이름만 남깁니다. AI가 쓴 원문은 사용자 글이 섞일 수 있어 남기지 않습니다(R-22). 원문은 지시문 시험에서 지어낸 사례로만 봅니다.
- 형식 변환 실패면 1번 자동으로 다시 부르고(`guna.answer.regenerations`), 또 실패하면 `error`, `temporary`입니다. 거절, 길이 초과, 호출 실패는 다시 부르지 않습니다. 거절과 길이 초과는 다시 불러도 같을 가능성이 크고, 호출 실패는 SDK가 이미 다시 시도했기 때문입니다.
- 다시 부르는 것은 생성을 시작한 때(`generating_since`)부터 2분 안일 때만입니다(`guna.answer.regenerate-within`). 한 번 부르는 데 최악 약 1분 30초(아래)가 걸리므로, 다시 불러도 멈춘 생성 복구의 5분 전에 끝납니다. 2분이 지났으면 다시 부르지 않고 `error`, `temporary`로 끝냅니다. 돈을 쓰고도 복구가 먼저 오류로 바꿔 답을 버리게 되는 것을 막기 위해서입니다.
- 재시도는 SDK에 맡깁니다. 기본으로 2번 더 시도하고(모두 3번), 대상은 연결 오류, 시간 초과, 408, 409, 429, 5xx입니다. `retry-after` 헤더가 있으면 그만큼 기다립니다.
- 오류는 메시지를 읽지 않고 상태 코드와 오류 코드로 나눕니다. Anthropic 문서가 메시지는 바뀔 수 있으니 가려내는 데 쓰지 말라고 하기 때문입니다 (오류 문서, 2026-12-18 확인).
  - `temporary`: 응답을 받지 못함(연결 오류, 시간 초과), `408`, `409`, `429`, `5xx`. SDK가 다시 시도하는 것과 같습니다.
  - `capacity`: 등급의 지출 상한(`429`이고 `error.details.error_code`가 `enforced_spend_limit_reached`, 자바 예외 `EnforcedSpendLimitReachedException`)과 그 밖의 모든 `4xx`.
  - 직접 정한 월 한도는 `400`(`invalid_request_error`)으로 오고 따로 붙는 오류 코드가 없어, 메시지를 읽지 않으면 "보낸 요청이 잘못됨"과 구분할 수 없습니다. 둘 다 운영자가 손봐야 하고 다시 눌러도 같으므로 함께 `capacity`로 둡니다. `401`(인증 실패), `402`(결제 문제), `403`, `404`(모델 없음)도 같습니다.
  - 실제 한도 오류는 일부러 일으킬 수 없어, 형태는 공식 문서로 확인하고 가짜 서버로 테스트합니다.
- 제한 시간은 시도마다 30초입니다(SDK 기본값 10분은 시도마다 따로 잽니다). T-30에서 잰 시간이 최대 7.6초였고, 2,000자 글에도 넉넉한 값으로 잡았습니다. 한 번 부르는 데 최악은 `3 × 30초 + 재시도 사이 대기(0.5~8초씩)`로 약 1분 30초입니다. 자동 재생성을 더해도 위 2분 규칙 때문에 약 3분 30초 안에 끝납니다.
- 예외는 서버가 `retry-after`로 길게 기다리라고 할 때입니다. SDK가 그만큼 기다리므로 5분을 넘길 수 있습니다. 이때는 멈춘 생성 복구가 `error`로 바꾸고 늦게 온 답은 저장 조건(5.1) 때문에 버려집니다. 데이터는 망가지지 않고 드문 경우라 따로 막지 않습니다.

### 5.4 멈춘 생성 복구 (R-12)

서버가 답을 만드는 도중에 재시작되면 세션이 `generating`에 남습니다. 1분마다 도는 예약 작업(`guna.answer.recover-every`, 앱이 뜬 뒤 1분부터)이 `generating_since`가 5분(`guna.answer.stuck-after`) 넘은 세션을 `error`(`temporary`)로 바꿉니다. 기준 시각(`:now - 5분`)은 자바에서 계산해 넘깁니다. 늦게 끝난 이전 작업은 상태가 `error`이거나 다시 시도로 `generation`이 바뀌어 있어 저장되지 않습니다.

- 앱이 꺼질 때는 도는 답 만들기를 30초까지 기다립니다(`spring.task.execution.shutdown`). 그 안에 끝난 작업은 결과를 저장하고, 넘은 작업은 사라져 위 복구가 정리합니다. 호스팅이 종료 신호 뒤 강제로 끄기까지 주는 시간은 호스팅을 정할 때 확인해 맞춥니다 (D-2).
- 기다리는 동안 저장할 수 있도록 `answerExecutor`는 DB 연결(`dataSource`)과 AI 호출 객체(`interpreter`)보다 먼저 닫히게 합니다(`@DependsOn`). 부트의 `applicationTaskExecutor`를 그대로 쓰면 DB 연결이 먼저 닫혀, 기다린 작업이 저장하지 못하는 것을 테스트로 확인했습니다.

## 6. 예약 작업

| 작업 | 주기 | 내용 | 관련 |
|---|---|---|---|
| 삭제 (`Cleanup`) | 1시간 | `expires_at`이 지난 세션을 지웁니다. 그 세션의 `feedback`과 `llm_calls`도 한 트랜잭션에서 함께 지웁니다. 90일 지난 `feedback`, `access_logs`, `llm_calls`도 지웁니다. | R-40~R-43, R-46 |
| 멈춘 생성 복구 | 1분 | 5.4 | R-12 |
| 횟수 제한 카운터 정리 (`RateLimiter`) | 1분 (`guna.rate-limit.per`) | 1분 넘게 요청이 없던 IP를 서버 메모리에서 지웁니다. DB는 쓰지 않습니다. | R-50 |
| 하루 집계 (`DailyStats`) | 1시간 (`guna.stats.every`) | 한국 시간으로 어제 수치를 다시 세어 `daily_stats`에 넣습니다. `INSERT ... ON CONFLICT (day) DO UPDATE`로 넣어 두 번 돌아도 결과가 같습니다. | R-71 |

- 삭제 작업이 늦어도 API는 `view_until`이 지난 세션을 없는 것으로 다룹니다 (R-44).
- 삭제는 넷 다 한 작업으로 1시간마다 돕니다. 하루마다 도는 작업은 앱이 뜬 때부터 세므로, 하루 안에 다시 배포하면 돌지 않을 수 있기 때문입니다. 지울 것이 없으면 인덱스만 보고 끝납니다.
- 하루 집계도 같은 이유로 1시간마다 어제를 다시 셉니다. 주기는 앱이 뜬 때부터 세므로, 배포 간격보다 길면 한 번도 돌지 않는 날이 생깁니다. 다음 날 중 한 번이라도 돌면 빠지지 않고, 다음 날 내내 앱이 꺼져 있으면 그 날은 줄이 없습니다. 지난 날은 다시 세지 않습니다. 기한이 지난 세션이 지워지면 수가 줄기 때문입니다.
- 보관 기간과 주기는 `guna.retention`(`feedback`, `access-logs`, `llm-calls`, `cleanup-every`)과 `guna.session.keep`에서 읽습니다. 로그에는 지운 줄 수만 남깁니다.
- 결과 링크를 닫는 일(R-48)은 조회할 때 `view_until`을 보는 것으로 끝나므로 예약 작업이 필요 없습니다.
- 서버가 한 대라고 가정합니다. 배포 중 두 대가 잠깐 겹쳐도 괜찮게, 모든 예약 작업은 여러 번 돌아도 결과가 같게 만듭니다 (조건 붙은 UPDATE·DELETE, 집계는 upsert). 잠금은 서버를 늘릴 때 다시 봅니다 (D-2).

## 7. 남용과 비용 방지

| 장치 | 내용 | 관련 |
|---|---|---|
| 요청 횟수 제한 | IP별로(IPv6는 앞 64비트가 같으면 같은 IP) A-01, A-03, A-04, A-05를 합쳐 1분에 10번까지. 넘으면 `429`와 `Retry-After`(초). 카운터는 서버 메모리에 둡니다. | R-50 |
| 하루 생성 상한 | 환경 변수 `DAILY_GENERATION_CAP` (초안 200, 설정 `guna.generation.daily-cap`). 한국 시간 자정 이후의 `llm_calls` 줄 수로 셉니다. 자정 시각은 자바에서 `Clock`과 `Asia/Seoul`로 구해 넘깁니다. 실패한 호출도 포함됩니다. 상한에 닿아 거절하면 답 만들기와 세션 만들기 모두 경고 로그를 남깁니다. 알림 도구(D-17)가 생기기 전까지 운영자가 볼 수 있는 신호는 이것뿐입니다. | R-51, R-52 |
| 본문 크기 제한 | 요청 본문 64KB까지 | |
| Anthropic 월 한도 | 콘솔에서 월 지출 한도를 설정합니다 (운영자). | |

- 요청 횟수 제한은 `RateLimitFilter`가 맡습니다. 접속 기록 필터 안쪽, 본문 크기 필터 바깥에서 돌아, `429`는 접속 기록에 남고 본문이 너무 큰 요청도 횟수에 셉니다.
  - IPv4는 주소 그대로, IPv6는 앞 64비트(/64)로 묶어 셉니다. IPv6는 집이나 기기 하나가 /64 묶음을 통째로 받아, 주소만 바꿔 제한을 피할 수 있기 때문입니다. 회사망이나 VPN처럼 여러 사람이 /64 하나를 함께 쓰면 같이 막힐 수 있습니다. 접속 기록에는 주소를 그대로 남깁니다.
  - IP마다 최근 1분 동안 받은 요청의 시각을 들고, 10개가 차면 막습니다(슬라이딩 창). 막은 요청은 세지 않습니다. 거절된 요청(`400`, `409`, `413` 등)은 셉니다.
  - `Retry-After`는 가장 오래된 요청이 1분 창에서 빠질 때까지 남은 시간을 초로 올림한 값입니다(적어도 1초). 화면은 `detail`만 읽습니다.
  - 횟수와 시간은 `guna.rate-limit`(`requests`, `per`)에서 읽습니다 (D-5). 테스트는 모두 같은 IP에서 보내므로 `build.gradle.kts`에서 횟수를 크게 풀고, 제한 테스트만 따로 낮춥니다.
  - 1분 넘게 요청이 없던 IP는 1분마다 메모리에서 지웁니다 (6장).
- 하루 상한은 `DailyCap`이 셉니다. A-01은 글을 확인한 뒤, 답 만들기는 AI를 부르기 직전마다(다시 만들기 포함) 봅니다 (5.1).
  - 세기와 부르기 사이에 다른 답 만들기가 끼면 동시에 도는 수만큼 상한을 넘을 수 있습니다. 평소에 닿지 않게 크게 두는 비상 장치라 잠금을 두지 않습니다.
  - 세다가 DB 오류가 나면 부르지 않습니다. 답 만들기는 `error`(`temporary`), A-01은 `500`입니다.
- 프록시 뒤에서 실제 IP를 읽는 방법은 호스팅에 따라 다릅니다. 코드는 `getRemoteAddr()`만 읽고, 호스팅을 정할 때 `server.forward-headers-strategy: native`와 프록시 대역(`server.tomcat.remoteip.*`)을 설정합니다 (3.4, D-2).

## 8. 기록과 오류 추적

- 서버 로그에는 [개발 규칙](05-conventions.md) 6장의 목록만 남깁니다. 글, 별칭, 한 줄은 남기지 않습니다 (R-22).
- 오류를 기록할 때는 오류 종류와 상태 코드만 남기고, 요청 본문이 섞일 수 있는 메시지는 남기지 않습니다.
- 예외 객체를 로거에 넘기지 않습니다(`log.error("...", e)` 금지). 스택 추적 첫 줄에 메시지가 그대로 찍히기 때문입니다. 예외 클래스 이름만 남깁니다.
- 오류 추적 도구로 보내기 전에 요청 본문을 떼어 냅니다.
- 서버 로그와 오류 추적 도구로 보내기 전에 주소의 세션 번호와 IP를 가립니다. 둘 다 90일 넘게 두지 않습니다 (R-23).
- 호스팅이 따로 남기는 요청 로그의 보관 기간은 호스팅을 정할 때 확인합니다 (D-2).
- 사용자 글은 분석 도구나 지시문 관리 도구로 보내지 않습니다.

## 9. 환경과 설정

| 환경 | 용도 | AI 호출 | DB |
|---|---|---|---|
| local | 개발 | 키가 없으면 예시 결과, 있으면 실제 호출 | 로컬 Postgres |
| prod | 실제 서비스 | 실제 호출 | 관리형 Postgres (D-2에 따라 방법이 달라집니다) |

| 환경 변수 | 설명 |
|---|---|
| `ANTHROPIC_API_KEY` | API 키. 저장소에 올리지 않습니다. local과 prod는 다른 키를 씁니다. 프로토타입은 이 값과 `ANTHROPIC_AUTH_TOKEN`이 둘 다 없을 때 예시 결과 모드로 돕니다. |
| `MODEL` | 모델 이름 (D-18) |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | DB 연결. 주소는 `jdbc:postgresql://...` 형식입니다. |
| `DAILY_GENERATION_CAP` | 하루 생성 상한 |
| `SENTRY_DSN` | 오류 추적 |

- 프로토타입의 `MOCK`과 `PORT`는 옮기지 않습니다. 예시 결과 모드는 local 환경에서 키가 없을 때만 켜지고, 포트는 스프링과 호스팅의 설정을 따릅니다.
- local은 스프링 프로필 `local`입니다. `./gradlew test`는 이 프로필을 고르고, `./gradlew bootRun`과 `bootTestRun`은 `SPRING_PROFILES_ACTIVE`가 없을 때만 고릅니다. 프로필이 `local`이 아니거나(아무것도 고르지 않은 경우 포함) `prod`가 켜져 있으면, API 키가 없을 때 앱이 뜨지 않습니다. 배포 설정을 빠뜨려도 키 없이 예시 결과가 나가지 않게 하려는 것입니다. IDE에서 바로 실행할 때는 프로필 `local`을 직접 넣습니다.
- 어떤 AI를 쓸지는 `AiConfig` 한 곳에서 정합니다. 키가 있으면 실제 호출, 키가 없고 `local`이면서 `prod`가 아니면 예시 결과, 그 밖에는 앱이 뜨지 않습니다.
- 테스트는 셸에 키가 있어도 키 없이 뜹니다. `build.gradle.kts`가 테스트에서 `guna.ai.api-key`를 빈 값으로 고정합니다. 실제로 부르는 지시문 시험(`PromptSuiteTest`)만 셸의 `ANTHROPIC_API_KEY`를 `guna.ai.api-key`에 넣습니다. 그 밖의 설정은 앱과 같습니다.
- 키 파일을 스프링이 자동으로 읽게 하지 않습니다. 자동으로 읽으면 local이 늘 실제 호출을 해서 예시 결과 모드를 쓸 수 없기 때문입니다. 실제로 부를 때만 셸에서 직접 불러옵니다.
- 예시 결과 모드는 짧은 글 기준만 빼고 프로토타입과 같게 합니다. 1.8초(`guna.answer.example-delay`) 뒤에 답하고, 짧은 글은 실제 호출과 같이 R-67로 글 부족(S-06)이 되고, 그 밖에는 고정 예시 문장을 줍니다. 고정 예시 문장은 아래와 같습니다 (프로토타입에서 옮김). `(이/가)`, `(과/와)`는 앞 이름의 끝 글자에 받침이 있으면 앞의 것, 없으면 뒤의 것을 붙입니다. 끝 글자가 한글이 아니면 받침이 없는 것으로 봅니다.
  - A의 마음: `(예시 결과) {A이름}(이/가) 왜 그런 마음이었을지 여기에 한 문장으로 나와요.`
  - B의 마음: `{B이름}(이/가) 왜 그런 마음이었을지 여기에 한 문장으로 나와요.`
  - 제안: `{A이름}(과/와) {B이름} 두 사람 모두에게 이렇게 해 보면 좋겠다는 제안이 여기에 한 문장으로 나와요.`

## 10. 테스트

| 종류 | 확인하는 것 |
|---|---|
| 단위 | 입력 다듬기와 확인 (R-01~R-06), 결과 처리 표 (5.3) |
| 통합 (실제 Postgres, 가짜 AI) | 응답에 4.3의 헤더가 붙는다 (prod 전용인 HSTS와, T-58 전의 CSP 전체는 빼고). 전체 흐름, 동시에 B가 두 번 보내도 생성은 한 번 (R-10), 어떤 응답에도 글이 없음 (R-20), 기한이 지난 세션은 `404` (R-44, R-48), `view_until`이 지나고 `expires_at` 전인 세션은 API에서 `404`지만 DB에는 남아 있다. 다시 시도와 응답도 `404`다. 서버 틀이 만든 것을 포함해 모든 오류 응답이 `detail`이 한국어 문장인 `ProblemDetail`이다. 삭제 작업, 상한에 닿았을 때의 동작 (R-52) |
| 지시문 시험 | `PromptSuiteTest`가 가상 사례(`src/test/resources/prompt-suite/cases.json`)를 앱과 같은 경로(`AnswerWork`, 다시 만들기, `llm_calls`)로 실제로 돌려 `build/prompt-suite.md`에 답, 결과 종류, `format_error` 수, 걸린 시간, 토큰 수를 씁니다. 형식 실패한 호출은 이유와 AI가 쓴 원문을 함께 씁니다. 한 사람의 글이 공백을 빼고 15자 넘게 그대로 나오면 표시하고, R-60~R-66과 P-2는 사람이 읽고 판단합니다. 지시문이나 모델을 바꿀 때마다 돌립니다. 실제 호출이라 비용이 들어 `GUNA_REAL_CALL=1`과 키가 있을 때만 돌고, CI에서는 돌리지 않습니다. |

## 11. 배포

1. 작업마다 짧은 브랜치를 만들고 `main`으로 합칩니다.
2. GitHub Actions가 빌드와 테스트를 돌립니다.
3. `main`에 합쳐지면 호스팅이 자동으로 배포합니다 (D-2에 따라 방법이 달라집니다).
4. 배포 뒤 `/api/health`와 실제 한 번 써 보기로 확인합니다.
5. 문제가 있으면 호스팅의 이전 배포로 되돌립니다 (D-2에 따라 방법이 달라집니다). DB 변경은 이전 코드에서도 돌아가도록 더하는 방향으로만 합니다.

## 12. 처리방침과 구현의 대응

처리방침(`privacy.html`)에 적은 것이 실제로 지켜지는지 보는 표입니다.

| 처리방침 | 구현 |
|---|---|
| 1. 수집 항목: 글, 별칭, 응답과 한 줄, 접속 기록 | `sessions`, `feedback`, `access_logs`, `llm_calls` |
| 2. 목적: 답 생성, 품질 점검·개선. AI 학습에 쓰지 않음 | 글은 Anthropic API 호출과 운영자 조회에만 씁니다. |
| 3. 글·답·별칭 3개월, 상대가 안 쓰면 3일, 결과 링크 7일 | `expires_at`, `view_until`, 삭제 작업 (R-40, R-41, R-44, R-48) |
| 3. 응답과 한 줄 3개월 | 삭제 작업 (R-42) |
| 3. 접속 기록 3개월 | 삭제 작업 (R-43) |
| 3. 답을 만든 기록(세션 번호, 토큰 수) 90일 — 처리방침에는 적지 않음 (D-8) | 삭제 작업 (R-46) |
| 4. Anthropic으로 보내는 항목: 글과 별칭 | 5.2의 사용자 메시지. 그 밖의 것은 보내지 않습니다. |
| 4. Anthropic 쪽 보유 최대 30일, 암호화된 통신, AI 학습에 쓰지 않음 | Anthropic의 약관과 공식 문서에 달린 내용입니다. 처리방침 문장은 그대로 둡니다 (D-8). |
| 4. 다른 처리 업체(호스팅, DB, 오류 추적) — 처리방침에 아직 없음 | 업체를 정한 뒤 적습니다 (D-2, D-3, D-17, T-52) |
| 5. 만 14세 이상만 이용 | 처리방침에만 적습니다. 화면에서 나이를 묻거나 확인하지 않습니다. |
| 5. 열람·정정·삭제·처리정지 요청을 10일 안에 처리 | 운영자가 세션 번호로 `sessions`, `feedback`, `llm_calls`를 조회하거나 지웁니다 (R-45, R-72). `access_logs`와 `daily_stats`에는 세션 번호가 없습니다 (R-47). 요청이 오면 그때 이메일로 답합니다 (D-10). |
| 6. HTTPS, 저장소 접근은 운영자로 제한 | 호스팅의 HTTPS, DB 계정은 운영자만 보유 |
| 7. 광고·추적용 쿠키를 쓰지 않음. 누구인지 기억하려고 브라우저 저장소만 사용 | 쿠키를 쓰지 않습니다. 브라우저 저장소에 역할(R-30)과 답한 값(R-33)을 둡니다. 답한 값은 처리방침 문장에 없지만 문장은 그대로 둡니다 (D-8). |
| 9. 보호책임자, 맨 아래의 시행일 | D-8, T-52 |

- 호스팅, DB 업체, 오류 추적 도구를 정하면 처리방침 4번(위탁과 국외 이전)에 적을 업체가 늘 수 있습니다. 업체를 정할 때 함께 확인합니다.
