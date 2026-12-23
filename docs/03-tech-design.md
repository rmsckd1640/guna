# 그랬구나 기술 설계서

- 함께 보는 문서: [기획서](01-prd.md), [기능 명세서](02-functional-spec.md), [작업 목록](04-tasks.md)
- 이 문서는 기능 명세서의 규칙(R-번호)을 어떻게 구현할지 정합니다.
- 버전과 라이브러리 이름은 [개발 규칙](05-conventions.md) 1장에 있습니다.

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
- 바깥: 오류 추적 도구, 외부 상태 확인, Anthropic 월 한도 설정
- 개발: GitHub (main + 짧은 브랜치) → Actions (빌드·테스트) → Fly.io 자동 배포 (11장)

- 세션의 모든 상태는 DB에 있습니다. 서버 메모리에는 요청 횟수 제한의 카운터와 진행 중인 답 만들기 작업만 둡니다. 서버가 재시작되면 둘 다 사라져도 괜찮습니다. 카운터는 처음부터 다시 세고, 끊긴 작업은 세션이 `generating`으로 남아 멈춘 생성 복구(5.4)가 `error`로 바꿉니다.
- 화면은 `index.html`, `session.html`, `privacy.html`과 그 스크립트·스타일 파일을 스프링이 정적 파일로 내려줍니다.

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

서버는 스프링 부트와 자바입니다 (D-1). 버전과 도구는 [개발 규칙](05-conventions.md) 1장에 있습니다.

| 자리 | 선택 | 상태 |
|---|---|---|
| 호스팅 | Fly.io 도쿄(`nrt`). 설정은 `fly.toml`, 이미지는 `Dockerfile` | 확정 (D-2) |
| DB 업체 | Fly.io 관리형 Postgres 도쿄 | 확정 (D-3) |
| 오류 추적 | Sentry 무료 요금제(Developer). 오류 보관 30일. 보내는 것은 8장 | 확정 (D-17) |
| 가동 확인 | UptimeRobot 무료 요금제. 5분마다 바깥에서 `/api/health`를 확인하고 실패하면 운영자에게 이메일을 보냅니다 | 확정 (D-17) |
| 도메인 | `guna.kr` (가비아). 다른 주소는 4.3대로 넘깁니다 | 확정 (D-4) |
| 서비스 이메일 | `contact@guna.kr`. 받기는 ImprovMX 무료 전달로 운영자 Gmail에 넘깁니다. 보내기는 첫 답장 전에 무료 발송 서비스(SMTP)를 붙이거나 Zoho Mail Lite로 옮깁니다. 어느 쪽이든 운영자 개인 주소가 드러나지 않게 합니다 | 받기 확정, 보내기 미정 (D-4) |

## 3. 데이터

테이블 사이의 관계입니다. 칸 전체는 3.1~3.5와 3.8의 표에 있고, 그림에는 기본 키, 다른 테이블을 가리키는 칸, 흐름을 이해하는 데 필요한 칸만 적었습니다. 점선은 외래 키를 걸지 않은 관계입니다 (3.2).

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
    opinions {
        bigint id PK
        timestamptz created_at "세션과 잇지 않음"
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
| outcome | text | `ok`, `insufficient`, `refusal`, `format_error`, `error`. `format_error`는 5.3의 형식 실패(깨진 JSON, 정해진 값이 아닌 `status`, 빈 칸, 칸 안의 제어 문자, 칸 안의 괄호·태그)이고, `error`는 그 밖의 실패(응답을 받지 못함, 길이 초과 등)입니다. |
| created_at | 시각 | |

- 실제로 Anthropic을 부른 경우에만 한 줄을 남깁니다. 하루 상한에 걸려 부르지 않은 경우, 짧은 글(R-67), 예시 결과 모드(9장)는 남기지 않습니다.
- 다시 만들기(5.3)도 한 번 부른 것이므로 한 줄을 따로 남깁니다. 그래서 다시 만들기 전의 형식 실패도 셀 수 있습니다.
- `latency_ms`는 SDK의 재시도와 그 사이 대기를 포함한, 한 번 부르기의 전체 시간입니다.
- 기록을 남기지 못해도 답 저장은 막지 않습니다.

### 3.4 access_logs

처리방침 1번의 "IP, 접속 시각"입니다.

| 열 | 형식 | 설명 |
|---|---|---|
| id | identity, 기본 키 | |
| ip | text | |
| method, path | text | 요청 종류와 주소. 본문은 남기지 않습니다. 주소의 세션 번호는 `{id}`로 바꿔 저장합니다 (R-47). |
| status | 정수 | 응답 코드 |
| created_at | 시각 | |

- `/api/health`와 2~3초마다 오는 상태 확인(A-02)은 줄 수가 많아지므로 남기지 않습니다. 보내는 요청(A-01, A-03, A-04, A-05, A-07)과 화면 첫 접속(`/`, `/privacy`, `/s/{id}`)만 남깁니다. 보내는 요청은 요청 횟수 제한(7장)이 세는 요청과 같습니다.
- 접속 기록 필터는 요청 횟수 제한 필터와 본문 크기 필터보다 바깥에서 돌아, 막힌 요청(`429`, `413`)과 오류 응답도 응답 코드와 함께 남깁니다. 기록을 넣은 뒤 응답을 내보내므로, 손님이 응답을 받았을 때는 기록이 이미 있습니다.
- IP는 `request.getRemoteAddr()`만 읽고 `X-Forwarded-For`를 직접 읽지 않습니다. 프록시 뒤에서 실제 IP로 바꾸는 일은 부트 설정에 맡깁니다. prod에서는 `server.forward-headers-strategy: native`를 켜고, Fly.io 프록시가 붙이는 `Fly-Client-IP`를 `server.tomcat.remoteip.remote-ip-header`로 읽습니다. Tomcat은 사설 주소(기본 `internal-proxies`)에서 온 연결의 헤더만 믿으므로, 인터넷에서 바로 들어온 연결이 넣은 헤더는 받아들이지 않습니다. 사용자가 `Fly-Client-IP`나 `X-Forwarded-For`를 넣어 보내도 Fly.io 프록시가 실제 IP로 덮어쓰는 것을 실제 배포에서 확인했습니다 (T-61). `framework` 값은 헤더를 검사 없이 믿으므로 쓰지 않습니다. 이 설정을 하지 않으면 모든 접속이 프록시 IP 하나로 보여, 접속 기록이 쓸모없어지고 모든 사용자가 요청 횟수 제한(R-50) 하나를 나눠 씁니다 (D-2).

### 3.5 daily_stats

기획서 9번의 지표를 세기 위한 하루 집계입니다. 글 내용과 세션 번호는 넣지 않습니다. 세션이 지워져도 숫자는 남습니다.

| 열 | 설명 |
|---|---|
| day | 날짜 (한국 시간), 기본 키 |
| sessions_created | 만들어진 세션 수 |
| b_submitted | B까지 쓴 세션 수 |
| done_ok, done_insufficient | 정상 결과 수, 글 부족 수 |
| generation_errors | 오류로 끝난 호출 수(`error`, `format_error`). 기획서 9의 오류율입니다. |
| generations | 전체 호출 수 (다시 만들기 포함). `llm_calls` 줄 수라 실제로 부른 것만 셉니다 (3.3) |
| fb_yes, fb_no | 응답 수 |
| input_tokens, output_tokens | 토큰 합계 |
| cache_read_tokens, cache_write_tokens | 캐시 토큰 합계. 건당 비용을 계산하려면 네 가지 토큰 수가 모두 필요합니다. |
| model | 그날 가장 많이 부른 모델 이름. 비용을 계산할 때 단가를 찾는 데 씁니다. 모델을 바꾼 날의 비용은 `llm_calls`에서 직접 계산합니다. |
| rel_couple, rel_family, rel_friend, rel_coworker, rel_other, rel_none | 그날 만들어진 세션 수를 관계별로 센 값. 고르지 않은 것은 `rel_none`입니다. 관계 값이 다섯 개로 정해져 있어 칸으로 두고, 기간 합계를 `SUM`으로 바로 구합니다. 알릴 곳을 정할 때 씁니다 (D-11). |

- 날짜는 한국 시간입니다. 세션은 만든 때(`sessions_created`, 관계), B가 쓴 때(`b_submitted`), 답이 나온 때(`done_ok`, `done_insufficient`)로 각각 그날에 셉니다. 응답은 마지막으로 응답한 때로 셉니다.

### 3.6 백업과 연결

백업은 기획서 D-3에 있습니다. HTTP로 온 요청은 Fly.io 프록시가 HTTPS로 넘깁니다(`fly.toml`의 `force_https`). 서버와 DB 사이는 TLS입니다. DB 주소에 `sslmode=require`를 붙여, 암호화되지 않으면 연결하지 않습니다.

### 3.7 제약과 인덱스

실제 제약과 인덱스는 `db/migration`의 V 파일들에 있습니다. 기본 키와 `CHECK`의 일반 규칙은 [개발 규칙](05-conventions.md) 7장을 따릅니다.

- 값이 정해진 칸은 Postgres `enum` 타입이 아니라 `CHECK`로 막습니다. `enum`은 값을 빼거나 바꾸기 번거롭기 때문입니다.
- `feedback (session_id, who)`에 UNIQUE를 겁니다. "같은 줄을 고친다"를 `INSERT ... ON CONFLICT (session_id, who) DO UPDATE`로 하는데, UNIQUE가 없으면 이 문장이 오류를 냅니다.
- 외래 키를 걸지 않아 인덱스가 저절로 생기지 않습니다. 반복 작업(삭제, 하루 상한, 멈춘 생성 복구)이 한 칸으로 골라내는 조회에 인덱스를 둡니다. 지금 규모에서는 없어도 빠르지만, 같은 기준으로 처음부터 둡니다.
- 멈춘 생성 복구(5.4)의 인덱스는 `state = 'generating'`인 줄만 담는 부분 인덱스입니다. 복구 조회는 `state = 'generating'`을 SQL에 글자로 적습니다. `:state`처럼 값으로 넘기면 반복 실행 중에 이 인덱스를 쓰지 않을 수 있습니다.
- 하루 집계는 세션을 만든 날, B가 쓴 날, 끝난 날처럼 여러 칸으로 세므로 인덱스 하나로 덮이지 않습니다. 표를 한 번 읽어 셉니다.

### 3.8 opinions

의견 보내기(F-16)로 받은 의견입니다.

| 열 | 형식 | 설명 |
|---|---|---|
| id | identity, 기본 키 | |
| text | text | 의견. 길이는 서버가 봅니다 (R-08) |
| created_at | 시각 | 보낸 때. 삭제 기한(R-49)을 여기서부터 셉니다 |

- 세션 번호와 IP를 넣지 않습니다. `feedback`은 세션마다 받는 "내 마음과 맞나요?" 응답이라 표를 따로 둡니다.

## 4. API

응답 모양과 오류 형식은 [개발 규칙](05-conventions.md) 4·5장을 따릅니다. 모든 응답에 4.3의 헤더를 붙입니다.

- 세션 번호가 들어가는 모든 API는 세션이 없거나 `view_until`이 지났으면 `404`를 줍니다 (R-44, R-48). API는 `view_until`만 봅니다. `expires_at`은 삭제 작업만 봅니다.
- 모든 요청: 본문이 64KB를 넘으면 `413`입니다. 보내는 요청(A-01, A-03, A-04, A-05, A-07)은 횟수 제한에 걸리면 `429`입니다 (R-50). 아래 API마다 다시 적지 않습니다.

### 4.1 목록

| 번호 | 요청 | 하는 일 | 관련 |
|---|---|---|---|
| A-01 | `POST /api/sessions` | A의 글로 세션을 만듭니다. | F-01 |
| A-02 | `GET /api/sessions/{id}` | 상태와 결과를 줍니다. | F-02, F-05 |
| A-03 | `POST /api/sessions/{id}/b` | B의 글을 받고 답 만들기를 시작합니다. | F-03, F-04 |
| A-04 | `POST /api/sessions/{id}/retry` | 오류 상태에서 다시 만듭니다. | F-07 |
| A-05 | `POST /api/sessions/{id}/feedback` | "내 마음과 맞나요?" 응답을 저장합니다. | F-08 |
| A-06 | `GET /api/health` | 서버와 DB가 살아 있는지 알려 줍니다. | F-13 |
| A-07 | `POST /api/opinions` | 의견을 저장합니다. | F-16 |

화면 주소: `GET /`(`index.html`), `GET /s/{id}`(`session.html`), `GET /privacy`(`privacy.html`).

- 화면 파일은 `Cache-Control: no-store`로 보냅니다.
- 글꼴은 Pretendard 조각 파일을 `/fonts/pretendard-1.3.9/`에 두고, 화면에 쓰인 글자가 든 조각만 받습니다 (D-9).
- `/fonts/` 아래 글꼴 파일은 `Cache-Control: max-age=31536000, public, immutable`(1년)로 보냅니다. 폴더 이름에 판 번호가 있어서, 글꼴을 바꾸면 주소가 바뀌고 브라우저가 새로 받습니다.
- `/s/{id}`와 `/privacy`가 아닌 화면 주소는 모두 `index.html`로 넘깁니다. `/`도 forward 없이 바로 줍니다. Tomcat은 forward가 끝나면 응답을 닫아, 접속 기록보다 응답이 먼저 나가기 때문입니다.
- `/api`와 `/api/` 아래 주소, `/fonts/` 아래 주소, 점이 든 파일 주소(`/favicon.ico` 등)는 화면 주소가 아니라서, 없으면 `404` 오류 응답을 줍니다.
- `session.html`은 `index.html`과 같은 화면이고 제목과 공유 미리보기(`og:`) 문구만 다릅니다. 메신저는 스크립트를 돌리지 않고 HTML만 읽으므로 화면 스크립트로는 문구를 나눌 수 없습니다. 나머지가 달라지면 `ScreenTest`가 실패합니다.
- 미리보기 그림은 `share.png`(1200×630)입니다. 메신저는 그림을 주소로 기억하므로, 그림을 바꾸면 파일 이름도 바꿉니다.
- 끝에 `/`가 붙은 `/s/{id}/`도 `/s/{id}`와 같게 다룹니다.

### 4.2 상세

**A-01 `POST /api/sessions`**

- 요청: `{ "text": "...", "name": "...", "relation": "..." }` (`name`, `relation`은 선택)
- 처리: R-02, R-03, R-05로 다듬고 R-01로 확인합니다. `relation`은 R-07의 값이 아니면 비웁니다. 글을 확인한 뒤, 하루 상한에 닿았으면 받지 않고 `503`입니다 (R-52). `created_at`은 `Clock`에서 얻고, `expires_at`과 `view_until`은 자바에서 `created_at + 3일`로 계산해 넣습니다 (R-40).
- 응답: `201 { "id": "..." }`
- 오류: `400` 글이 비었거나 김, 또는 요청을 읽지 못함 / `503` 하루 상한 (R-52)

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
- `mock`(예시 결과 모드 표시)은 예시 결과 모드일 때만 `"mock": true`로 넣고, 아니면 칸을 넣지 않습니다. 화면은 이 값이 참일 때 결과 위에 안내를 띄웁니다 (S-05).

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

  - `:now`는 `Clock`에서 얻고, `:viewUntil`(`:now + 7일`)과 `:expiresAt`(만든 때 + 90일)은 설정 값으로 자바에서 만듭니다. 만든 때는 처음에 세션을 확인할 때 함께 읽습니다. 바뀌지 않는 값이라 먼저 읽어도 됩니다.

  3. 답 만들기는 응답을 보낸 뒤 별도 작업으로 돌립니다 (5번).
- 응답: `200`, A-02와 같은 모양 (`state`는 `generating`)
- 오류: `400` 글 문제 또는 별칭이 A와 같음 (R-04) / `404` / `409` 이미 B가 씀

**A-04 `POST /api/sessions/{id}/retry`**

- 처리: `state = 'error'`일 때만 `generating`으로 바꾸고 다시 만듭니다 (R-11). A-03과 같은 방식의 조건부 UPDATE로 `generating_since = :now`, `generation = generation + 1`, `error_code = NULL`을 넣고 `RETURNING generation`으로 받습니다. 조건은 `WHERE id = :id AND state = 'error' AND view_until > :now`입니다. 다시 시도해도 `view_until`은 늘리지 않습니다 (R-48).
- 응답: `200`, A-02와 같은 모양
- 오류: `404` / `409` 오류 상태가 아님

**A-05 `POST /api/sessions/{id}/feedback`**

- 요청: `{ "who": "a | b", "answer": "yes | no", "note": "..." }` (`note`는 선택, 최대 300자)
- 처리: 세션이 `done`이고 결과가 `ok`이며 `view_until`이 지나지 않았을 때만 받습니다. `(session_id, who)`가 이미 있으면 고칩니다. 고칠 때 `created_at`도 지금으로 바꿔, 삭제 기한(R-42)을 마지막 응답부터 셉니다. 한 줄은 R-06대로 다듬고 300자에서 자릅니다.
- 오류 순서: `404` → `400` → `409`. A-03과 같습니다. 다만 본문이 JSON이 아니거나 칸의 형식이 틀리면(예: `answer`에 배열) 세션을 보기 전에 `400`이 납니다. A-03도 같습니다. 화면은 실패를 알리지 않습니다 (S-05).
- 응답: `200 { "ok": true }`
- 오류: `400` 값이 틀림 / `404` / `409` 결과가 정상으로 나온 세션이 아님
- 누가 보냈는지 서버가 확인할 방법은 없습니다. 로그인이 없기 때문이며(P-3), 화면이 글을 쓴 브라우저에서만 묻는 것으로 갈음합니다 (R-30).

**A-06 `GET /api/health`**

- DB에 간단한 조회를 한 번 해 보고 `200 { "ok": true }` 또는 `503`을 줍니다.
- Anthropic은 부르지 않습니다. 상태 확인이 비용을 만들면 안 됩니다.
- 바깥의 가동 확인(2장)이 이 주소를 주기적으로 부릅니다. `200`이 아니거나 응답이 없으면 운영자에게 알림이 갑니다.

**A-07 `POST /api/opinions`**

- 요청: `{ "text": "..." }`
- 처리: R-08로 다듬고 확인한 뒤 의견과 시각만 저장합니다. AI에게 보내지 않으므로 태그(R-05)는 지우지 않습니다.
- 응답: `200 { "ok": true }`
- 오류: `400` 의견이 비었거나 김, 또는 요청을 읽지 못함
- 의견을 읽는 API는 두지 않습니다. 로그인이 없어(P-3) 누구나 읽을 수 있게 되기 때문입니다. 운영자가 DB에서 읽습니다 ([운영 절차](06-operations.md) 6장).

### 4.3 응답 헤더

표에 따로 적지 않았으면 모든 응답(화면, API, 오류)에 붙입니다. Spring Security를 쓰지 않아 기본으로 붙지 않으므로 필터 하나로 붙입니다.

| 헤더 | 값 | 이유 |
|---|---|---|
| `Cache-Control` | `no-store` | 개인 결과가 브라우저와 중간 서버에 남지 않게 합니다. 글꼴 파일은 예외입니다. |
| `X-Content-Type-Options` | `nosniff` | 브라우저가 파일 종류를 멋대로 추측하지 않게 합니다. |
| `Content-Security-Policy` | `default-src 'self'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'` | 화면이 우리 서버의 파일만 쓰게 해서, 사용자 글이나 AI 답에 스크립트가 섞여도 실행되지 않게 합니다(XSS의 두 번째 방어선). `frame-ancestors`는 다른 사이트가 화면을 틀 안에 넣지 못하게 하고, 처리방침이 같은 사이트의 틀(`<iframe src="/privacy">`)로 열리므로 `'none'`이 아니라 `'self'`입니다. |
| `Referrer-Policy` | `no-referrer` | 결과 링크는 아는 사람이면 누구나 여는 주소라, 다른 곳으로 주소가 새지 않게 합니다. |
| `X-Robots-Tag` | `noindex`. `/s/`와 `/api/` 응답에만 | 검색엔진이 결과 화면을 색인하지 않게 합니다. 처음 화면 `/`과 처리방침은 검색에 나와야 하므로 붙이지 않습니다. |
| `Strict-Transport-Security` | prod에서만(`guna.hsts.max-age`). `max-age=31536000`(1년). | 한 번 들어온 브라우저가 다음부터 HTTPS만 쓰게 합니다. 한번 길게 걸면 되돌리기 어려워서, 처음에는 하루로 두고 도메인(D-4)과 HTTPS를 확인한 뒤 공개 전에 늘렸습니다. `includeSubDomains`와 `preload`는 넣지 않습니다. 모든 하위 주소가 HTTPS여야 하고, `preload`는 브라우저 목록에서 빼는 데 몇 달이 걸리기 때문입니다. |

- 대표 주소는 `guna.kr`입니다(`guna.site.host`). `guna.fly.dev`와 `www.guna.kr`(`guna.site.redirect-from`)로 들어오면 `SiteHostFilter`가 같은 경로와 쿼리로 `308` 넘깁니다. 링크와 검색 결과가 한 주소로 모이게 하려는 것입니다. `308`이라 POST도 본문째 다시 보냅니다. 다른 필터보다 먼저 돌아 넘기는 요청은 접속 기록과 요청 횟수에 세지 않고, 호스팅의 상태 확인이 끊기지 않게 `/api/health`는 넘기지 않습니다. local과 테스트는 넘길 주소가 없어 넘기지 않습니다.
- `robots.txt`는 `/api/`만 막습니다. `/s/`를 막으면 검색엔진이 페이지를 열지 않아 `noindex`를 보지 못하고, 다른 곳에 링크가 걸리면 주소가 검색에 나올 수 있습니다 (Google 검색 센터 "noindex로 색인 차단" 문서).
- 이 CSP는 인라인 스크립트·스타일을 막습니다. 그래서 스크립트와 스타일은 별도 파일(`index.js`, `index.css`, `privacy.js`, `privacy.css`)에 두고, 아이콘도 `data:` 주소가 아닌 `favicon.svg` 파일로 둡니다. 화면 스크립트는 `style` 속성을 만들지 않고 `index.css`의 클래스를 붙입니다. 이 파일들도 화면 파일처럼 `no-store`로 보냅니다.
- 이 CSP는 우리 서버 파일 밖의 스크립트, 실행 중에 만드는 `<style>`, 인라인 스크립트를 막습니다. 브라우저에서 도는 외부 서비스(방문 분석, 브라우저용 오류 추적 등), 호스팅이 페이지에 끼워 넣는 스크립트, 새 화면 도구를 붙이면 CSP도 함께 고칩니다.
- 방문이 늘어 매번 받는 스크립트·스타일이 부담되면, 글꼴처럼 파일 이름에 판 번호를 붙이고 오래 캐시합니다. `index.html`과 `session.html`은 계속 `no-store`로 둡니다.

## 5. 답 만들기

### 5.1 흐름

1. A-03 또는 A-04가 상태를 `generating`으로 바꾼 뒤, 별도 실행기에 작업을 넘기고 바로 응답합니다.
   - 실행기는 부트의 빌더(`SimpleAsyncTaskExecutorBuilder`)로 만든 `answerExecutor`입니다. `spring.threads.virtual.enabled`로 가상 스레드를 켜서 작업마다 스레드 하나를 씁니다. 작업은 대부분 AI 답을 기다리는 시간이라 풀 크기를 정하지 않습니다. 동시에 도는 수는 요청 횟수 제한(R-50)이 줄이고, 하루 총량은 하루 상한(R-51)이 막습니다. 이 설정으로 웹 요청과 예약 작업도 가상 스레드로 돕니다.
   - `answerExecutor`가 있으면 부트는 `applicationTaskExecutor`를 만들지 않습니다. 나중에 `@Async`나 MVC 비동기를 쓰면 실행기를 따로 정해야 합니다.
   - 상태를 바꾸는 UPDATE는 트랜잭션으로 감싸지 않고 한 문장으로 바로 커밋한 뒤 작업을 넘깁니다. 커밋 전에 작업이 시작되면 바뀌기 전 상태를 읽을 수 있기 때문입니다.
   - AI 호출은 트랜잭션 밖에서 합니다. 호출이 길어도 DB 연결을 잡고 있지 않게 하기 위해서입니다.
2. 작업은 글 길이(R-67) → 하루 상한(R-51) 순서로 보고, 걸리면 AI를 부르지 않고 끝냅니다 (5.3). 하루 상한은 형식이 깨져 다시 만들 때도 부르기 직전마다 다시 확인합니다.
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

- 모델: 환경 변수 `MODEL` (지금 기본값 `claude-sonnet-5-5`를 가정합니다, D-18)
- 지시문: `interpret-prompt.md` 전체를 시스템 지시문으로 넣고 캐시 표시를 붙입니다.
- 사용자 메시지: 두 사람의 이름과, `<a_statement>`·`<b_statement>` 태그로 감싼 두 글. 아래 틀을 그대로 씁니다. 관계는 AI에게 보내지 않습니다 (D-19).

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
- 그 밖의 값: `max_tokens`는 `16000`, `effort`는 `medium`입니다. 지시문 시험(T-35)에서 형식 실패는 `effort`를 `high`로 올려도 7번(28번 호출)에서 5번으로만 줄었고, AI 답의 칸을 `a_feeling`, `b_feeling`으로 펼치자 0번(22번 호출)이 되었습니다. `effort`와 structured outputs는 둘 다 `output_config`에 들어가고, 자바에서는 `StructuredOutputConfig.builder().effort(...).format(결과 record.class)`로 함께 넣습니다. 공식 문서는 `max_tokens`가 클 때 스트리밍을 권하지만, 실제로 재 보니 4~8초에 끝나므로 스트리밍 없이 부릅니다 (아래 측정).
- 측정 (T-30): 한 번 부르기는 4~8초였습니다. 긴 글 1건에서 칸 안에 `','b':null}</br> I need to correct this.` 같은 글자가 섞였습니다. structured outputs는 칸이 있는지만 보장하고 칸 안의 내용은 보장하지 않습니다. 처리는 5.3에 적습니다.

### 5.3 결과 처리

| 경우 | 세션 | 화면 |
|---|---|---|
| 정상, `status`가 `ok` | `done`, `result_status = ok`, 답 저장 | S-05 |
| 정상, `status`가 `insufficient` | `done`, `result_status = insufficient` | S-06 |
| 종료 사유가 거절(`refusal`) | `done`, `result_status = insufficient` | S-06 |
| 종료 사유가 길이 초과(`max_tokens`) | `error`, `temporary` | S-07 |
| 형식 변환 실패, 또는 `status`가 `ok`·`insufficient`가 아님 | `error`, `temporary`. 예외 메시지에 답 원문이 있으므로 로그에 남기지 않습니다. | S-07 |
| 연결 오류, 시간 초과, 서버 쪽 오류, 요청 몰림 | `error`, `temporary` | S-07 |
| 지출 한도에 닿음, 인증 실패, 그 밖의 `4xx` | `error`, `capacity`. 다음 날에도 풀리지 않으므로 경고 로그와 함께 오류 추적 도구로 알림을 보내고(8장), 운영자가 고칩니다. | S-07 |
| 하루 상한에 닿아 부르지 않음 (5.1의 2번) | `error`, `capacity` | S-07 |
| 글이 짧아 부르지 않음 (5.1의 2번, R-67) | `done`, `result_status = insufficient`. 10자는 `guna.answer.min-text`입니다. | S-06 |
| 그 밖의 종료 사유, 예상하지 못한 예외 | `error`, `temporary` | S-07 |

- 응답을 읽기 전에 종료 사유를 먼저 확인합니다.
- `a_feeling`, `b_feeling`, `suggestion`에 `{`, `}`, `<`, `>` 중 하나가 있으면 형식 변환 실패로 봅니다 (5.2의 측정). 줄바꿈과 탭을 뺀 제어 문자(널 문자 등)가 있어도 형식 실패입니다. 널 문자는 Postgres text에 넣을 수 없어, 지시문 시험(T-35)에서 저장이 실패했습니다. 내용은 자르거나 고쳐서 쓰지 않습니다. 칸 앞뒤의 공백과 줄바꿈만 저장할 때 지웁니다. 영어가 섞였는지는 보지 않습니다. 별칭이 영어일 수 있기 때문입니다.
- 형식 실패 로그에는 이유(`json`, `status`, `blank`, `control`, `bracket`)와 걸린 칸 이름만 남깁니다. AI가 쓴 원문은 사용자 글이 섞일 수 있어 남기지 않습니다(R-22). 원문은 지시문 시험에서 지어낸 사례로만 봅니다.
- 형식 변환 실패면 1번 자동으로 다시 부르고(`guna.answer.regenerations`), 또 실패하면 `error`, `temporary`입니다. 거절, 길이 초과, 호출 실패는 다시 부르지 않습니다. 거절과 길이 초과는 다시 불러도 같을 가능성이 크고, 호출 실패는 SDK가 이미 다시 시도했기 때문입니다.
- 다시 부르는 것은 생성을 시작한 때(`generating_since`)부터 2분 안일 때만입니다(`guna.answer.regenerate-within`). 한 번 부르는 데 최악 약 1분 30초(아래)가 걸리므로, 다시 불러도 멈춘 생성 복구의 5분 전에 끝납니다. 2분이 지났으면 다시 부르지 않고 `error`, `temporary`로 끝냅니다. 돈을 쓰고도 복구가 먼저 오류로 바꿔 답을 버리게 되는 것을 막기 위해서입니다.
- 재시도는 SDK에 맡깁니다. `guna.ai.max-retries`(2)번 더 시도하고(모두 3번), 대상은 연결 오류, 시간 초과, 408, 409, 429, 5xx입니다. `retry-after` 헤더가 있으면 그만큼 기다립니다.
- 오류는 메시지를 읽지 않고 상태 코드와 오류 코드로 나눕니다. Anthropic 문서가 메시지는 바뀔 수 있으니 가려내는 데 쓰지 말라고 하기 때문입니다.
  - `temporary`: 응답을 받지 못함(연결 오류, 시간 초과), `408`, `409`, `429`, `5xx`. SDK가 다시 시도하는 것과 같습니다.
  - `capacity`: 등급의 지출 상한(`429`이고 `error.details.error_code`가 `enforced_spend_limit_reached`, 자바 예외 `EnforcedSpendLimitReachedException`)과 그 밖의 모든 `4xx`.
  - 직접 정한 월 한도는 `400`(`invalid_request_error`)으로 오고 따로 붙는 오류 코드가 없어, 메시지를 읽지 않으면 "보낸 요청이 잘못됨"과 구분할 수 없습니다. 둘 다 운영자가 손봐야 하고 다시 눌러도 같으므로 함께 `capacity`로 둡니다. `401`(인증 실패), `402`(결제 문제), `403`, `404`(모델 없음)도 같습니다.
  - 실제 한도 오류는 일부러 일으킬 수 없어, 형태는 공식 문서로 확인하고 가짜 서버로 테스트합니다.
- 제한 시간은 시도마다 30초입니다(SDK 기본값 10분은 시도마다 따로 잽니다). T-57에서 한쪽 글이 1,800자쯤인 사례까지 넣어, 제한 시간을 늘리고 재시도를 끈 채 잰 시간이 최대 9.7초였습니다. 한 번 부르는 데 최악은 `3 × 30초 + 재시도 사이 대기(0.5~8초씩)`로 약 1분 30초입니다. 자동 재생성을 더해도 위 2분 규칙 때문에 약 3분 30초 안에 끝납니다.
- 예외는 서버가 `retry-after`로 길게 기다리라고 할 때입니다. SDK가 그만큼 기다리므로 5분을 넘길 수 있습니다. 이때는 멈춘 생성 복구가 `error`로 바꾸고 늦게 온 답은 저장 조건(5.1) 때문에 버려집니다. 데이터는 망가지지 않고 드문 경우라 따로 막지 않습니다.

### 5.4 멈춘 생성 복구 (R-12)

서버가 답을 만드는 도중에 재시작되면 세션이 `generating`에 남습니다. 1분마다 도는 예약 작업(`guna.answer.recover-every`, 앱이 뜬 뒤 1분부터)이 `generating_since`가 5분(`guna.answer.stuck-after`) 넘은 세션을 `error`(`temporary`)로 바꿉니다. 기준 시각(`:now - 5분`)은 자바에서 계산해 넘깁니다. 늦게 끝난 이전 작업은 상태가 `error`이거나 다시 시도로 `generation`이 바뀌어 있어 저장되지 않습니다.

- 앱이 꺼질 때는 도는 답 만들기를 30초까지 기다립니다(`spring.task.execution.shutdown`). 그 안에 끝난 작업은 결과를 저장하고, 넘은 작업은 사라져 위 복구가 정리합니다. 호스팅은 종료 신호(`SIGTERM`) 뒤 40초를 기다린 다음 강제로 끕니다 (`fly.toml`의 `kill_timeout`).
- 기다리는 동안 저장할 수 있도록 `answerExecutor`는 DB 연결(`dataSource`)과 AI 호출 객체(`interpreter`)보다 먼저 닫히게 합니다(`@DependsOn`). 부트의 `applicationTaskExecutor`를 쓰면 DB 연결이 먼저 닫혀 저장하지 못하기 때문입니다.

## 6. 예약 작업

| 작업 | 주기 | 내용 | 관련 |
|---|---|---|---|
| 삭제 (`Cleanup`) | 1시간 | `expires_at`이 지난 세션을 지웁니다. 그 세션의 `feedback`과 `llm_calls`도 한 트랜잭션에서 함께 지웁니다. 90일 지난 `feedback`, `opinions`, `access_logs`, `llm_calls`도 지웁니다. | R-40~R-43, R-46, R-49 |
| 멈춘 생성 복구 | 1분 | 5.4 | R-12 |
| 횟수 제한 카운터 정리 (`RateLimiter`) | 1분 (`guna.rate-limit.per`) | 1분 넘게 요청이 없던 IP를 서버 메모리에서 지웁니다. DB는 쓰지 않습니다. | R-50 |
| 하루 집계 (`DailyStats`) | 1시간 (`guna.stats.every`) | 한국 시간으로 어제 수치를 다시 세어 `daily_stats`에 넣습니다. `INSERT ... ON CONFLICT (day) DO UPDATE`로 넣어 두 번 돌아도 결과가 같습니다. | R-71 |

- 삭제 작업이 늦어도 API는 `view_until`이 지난 세션을 없는 것으로 다룹니다 (R-44).
- 삭제는 모두 한 작업으로 1시간마다 돕니다. 하루마다 도는 작업은 앱이 뜬 때부터 세므로, 하루 안에 다시 배포하면 돌지 않을 수 있기 때문입니다. 지울 것이 없으면 인덱스만 보고 끝납니다.
- 하루 집계도 같은 이유로 1시간마다 어제를 다시 셉니다. 주기는 앱이 뜬 때부터 세므로, 배포 간격보다 길면 한 번도 돌지 않는 날이 생깁니다. 다음 날 중 한 번이라도 돌면 빠지지 않고, 다음 날 내내 앱이 꺼져 있으면 그 날은 줄이 없습니다. 지난 날은 다시 세지 않습니다. 기한이 지난 세션이 지워지면 수가 줄기 때문입니다.
- 결과 링크를 닫는 일(R-48)은 조회할 때 `view_until`을 보는 것으로 끝나므로 예약 작업이 필요 없습니다.
- 서버가 한 대라고 가정합니다. 배포 중 두 대가 잠깐 겹쳐도 괜찮게, 모든 예약 작업은 여러 번 돌아도 결과가 같게 만듭니다 (조건 붙은 UPDATE·DELETE, 집계는 upsert). 잠금은 서버를 늘릴 때 다시 봅니다 (D-2).
- 보관 기간과 주기는 `guna.retention`(`feedback`, `opinions`, `access-logs`, `llm-calls`, `cleanup-every`)과 `guna.session.keep`에서 읽습니다.

## 7. 남용과 비용 방지

| 장치 | 내용 | 관련 |
|---|---|---|
| 요청 횟수 제한 | IP별로 A-01, A-03, A-04, A-05, A-07을 합쳐 `guna.rate-limit`(`requests`, `per`)만큼 받습니다. 넘으면 `429`와 `Retry-After`(초). 카운터는 서버 메모리에 둡니다. | R-50, D-5 |
| 하루 생성 상한 | 환경 변수 `DAILY_GENERATION_CAP`(설정 `guna.generation.daily-cap`). 한국 시간 자정 이후의 `llm_calls` 줄 수로 셉니다. 자정 시각은 자바에서 `Clock`과 `Asia/Seoul`로 구해 넘깁니다. 실패한 호출도 포함됩니다. 상한에 닿아 거절하면 답 만들기와 세션 만들기 모두 경고 로그를 남깁니다. 셀 때 오늘 횟수가 상한의 `guna.generation.warn-at` 비율과 상한에 처음 닿으면 오류 추적 도구(8장)로 알림을 보냅니다. 막히기 전에 대응할 시간을 두려는 것이고, 비율은 공개 뒤 2주 수치를 보고 조정합니다. 알림은 각각 한국 시간 하루에 한 번이고, 자정에 저절로 풀려 운영자가 이슈를 닫을 때가 없으므로 날짜로 묶어 날마다 새 이슈가 되게 합니다. 보냈는지는 앱 메모리에 기억하므로 앱이 다시 뜨면 같은 날 한 번 더 갈 수 있습니다. | R-51, R-52, D-5 |
| 본문 크기 제한 | 요청 본문 64KB까지 | |
| Anthropic 월 한도 | 콘솔에서 월 지출 한도를 설정합니다 (운영자, D-14). | |

- 요청 횟수 제한은 `RateLimitFilter`가 맡습니다. 접속 기록 필터 안쪽, 본문 크기 필터 바깥에서 돌아, `429`는 접속 기록에 남고 본문이 너무 큰 요청도 횟수에 셉니다.
  - IPv6는 앞 64비트(/64)로 묶어 셉니다 (R-50). 집이나 기기 하나가 /64 묶음을 통째로 받아, 주소만 바꿔 제한을 피할 수 있기 때문입니다. 회사망이나 VPN처럼 여러 사람이 /64 하나를 함께 쓰면 같이 막힐 수 있습니다.
- 하루 상한은 `DailyCap`이 셉니다. A-01은 글을 확인한 뒤, 답 만들기는 AI를 부르기 직전마다(다시 만들기 포함) 봅니다 (5.1).
  - 세기와 부르기 사이에 다른 답 만들기가 끼면 동시에 도는 수만큼 상한을 넘을 수 있습니다. 평소에 닿지 않게 크게 두는 비상 장치라 잠금을 두지 않습니다.
  - 세다가 DB 오류가 나면 부르지 않습니다. 답 만들기는 `error`(`temporary`), A-01은 `500`입니다.

## 8. 기록과 오류 추적

- 서버 로그와 오류 추적 도구에 남기는 것과 남기지 않는 것은 [개발 규칙](05-conventions.md) 6장에 있습니다 (R-22, R-23).
- 오류 추적 도구(Sentry)로는 `ErrorReports`가 보냅니다. 보내는 때는 예상하지 못한 예외(전역 처리기, 필터에서 나 `/error`로 온 예외, 답 만들기, 호출 기록, 오류 저장, 접속 기록, 예약 작업, SDK가 스스로 잡는 잡히지 않은 스레드 예외)와 운영자가 알아야 하는 알림(AI 호출 막힘(5.3), 하루 상한(7장))입니다. 예약 작업이 실패하면 스프링의 기본 처리 대신 예외 클래스 이름만 로그에 남기고 보냅니다.
- 보내기 직전에 `ErrorScrubber`가 예외 메시지(원인 예외 포함), 요청 주소와 머리글, 사용자, 지난 기록(breadcrumb), 덧붙인 값을 지웁니다. 예외 종류와 스택 추적의 코드 위치는 남습니다. 요청 본문은 SDK 설정으로 보내지 않고, 성능 추적, 프로파일링, 로그 보내기는 켜지 않습니다. 사용자 정보가 없어도 Sentry 프로젝트 설정에서 IP 저장을 막아 둡니다.
- 서버 로그는 Fly.io가 7일 동안 둡니다([Fly.io 문서](https://fly.io/docs/monitoring/search-logs/)). 앱은 주소와 IP를 로그에 찍지 않습니다. 접속 기록은 DB(`access_logs`)에만 남깁니다 (3.4).
- 사용자 글은 분석 도구나 지시문 관리 도구로 보내지 않습니다.

## 9. 환경과 설정

| 환경 | 용도 | AI 호출 | DB |
|---|---|---|---|
| local | 개발 | 키가 없으면 예시 결과, 있으면 실제 호출 | 로컬 Postgres |
| prod | 실제 서비스 | 실제 호출 | Fly.io 관리형 Postgres (D-3) |

| 환경 변수 | 설명 |
|---|---|
| `ANTHROPIC_API_KEY` | API 키. 저장소에 올리지 않습니다. local과 prod는 다른 키를 씁니다. |
| `MODEL` | 모델 이름 (D-18) |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | DB 연결. 주소는 `jdbc:postgresql://...` 형식입니다. |
| `DAILY_GENERATION_CAP` | 하루 생성 상한 |
| `SENTRY_DSN` | 오류 추적 주소. 없으면(local, 테스트) 보내지 않습니다. prod는 `fly secrets`로 넣습니다. |

- prod는 스프링 프로필 `prod`입니다. `fly.toml`이 `SPRING_PROFILES_ACTIVE=prod`를 넣고, `application.yml`의 prod 칸이 실제 IP 헤더(3.4), HSTS(4.3), 대표 주소로 넘기기(4.3)를 켭니다. 키와 DB 연결 같은 비밀값은 `fly secrets`로 넣고 저장소에 두지 않습니다. DB 주소는 Fly.io가 주는 `postgres://` 주소를 `jdbc:postgresql://호스트:포트/DB?sslmode=require`와 사용자 이름, 비밀번호로 나눠 넣습니다. Machine은 한 대입니다(`fly scale count 1`). 첫 배포 때 Fly.io가 두 대를 만들면 한 대로 줄입니다.
- 예시 결과 모드를 켜는 환경 변수와 포트 환경 변수는 따로 두지 않습니다. 예시 결과 모드는 local 환경에서 키가 없을 때만 켜지고, 포트는 스프링과 호스팅의 설정을 따릅니다.
- local은 스프링 프로필 `local`입니다. `./gradlew test`는 이 프로필을 고르고, `./gradlew bootRun`과 `bootTestRun`은 `SPRING_PROFILES_ACTIVE`가 없을 때만 고릅니다. 프로필이 `local`이 아니거나(아무것도 고르지 않은 경우 포함) `prod`가 켜져 있으면, API 키가 없을 때 앱이 뜨지 않습니다. 배포 설정을 빠뜨려도 키 없이 예시 결과가 나가지 않게 하려는 것입니다. IDE에서 바로 실행할 때는 프로필 `local`을 직접 넣습니다.
- 어떤 AI를 쓸지는 `AiConfig` 한 곳에서 정합니다. 키가 있으면 실제 호출, 키가 없고 `local`이면서 `prod`가 아니면 예시 결과, 그 밖에는 앱이 뜨지 않습니다.
- 예시 결과 모드는 1.8초(`guna.answer.example-delay`) 뒤에 답하고, 짧은 글은 실제 호출과 같이 R-67로 글 부족(S-06)이 되고, 그 밖에는 고정 예시 문장을 줍니다. 고정 예시 문장은 아래와 같습니다. `(이/가)`, `(과/와)`는 앞 이름의 끝 글자에 받침이 있으면 앞의 것, 없으면 뒤의 것을 붙입니다. 끝 글자가 한글이 아니면 받침이 없는 것으로 봅니다.
  - A의 마음: `(예시 결과) {A이름}(이/가) 왜 그런 마음이었을지 여기에 한 문장으로 나와요.`
  - B의 마음: `{B이름}(이/가) 왜 그런 마음이었을지 여기에 한 문장으로 나와요.`
  - 제안: `{A이름}(과/와) {B이름} 두 사람 모두에게 이렇게 해 보면 좋겠다는 제안이 여기에 한 문장으로 나와요.`

## 10. 테스트

단위·통합 테스트 규칙은 [개발 규칙](05-conventions.md) 8장에 있습니다. 그 밖에 통합 테스트로 확인하는 것은 전체 흐름, B가 동시에 두 번 보내도 생성은 한 번(R-10), `view_until`이 지나고 `expires_at` 전인 세션이 API에서 `404`이고 DB에는 남음, 삭제 작업, 하루 상한에 닿았을 때의 동작(R-52)입니다. 입력 다듬기(R-01~R-06)와 결과 처리 표(5.3)는 단위 테스트로 확인합니다. 아래는 실제 AI를 부르는 시험입니다.

| 종류 | 확인하는 것 |
|---|---|
| 지시문 시험 | `PromptSuiteTest`가 가상 사례(`src/test/resources/prompt-suite/cases.json`)를 앱과 같은 경로(`AnswerWork`, 다시 만들기, `llm_calls`)로 실제로 돌리고 채점해, `build/prompt-suite-<이름>.md`에 씁니다. 사례는 확인할 규칙에 따라 갈래로 나뉩니다(관계별 기본, 글 부족, 지시 끼워 넣기, 한쪽이 명백히 잘못함, 한쪽 글에만 있는 일, 거친 글, 서로 다른 일, 약속 이해 차이, 형식, 긴 글, 폭력이나 위협). 사례의 두 글은 서로 보지 않고 각자 쓴 것처럼 씁니다. 그래서 글마다 누구와 무슨 일로 다퉜는지부터 적어, 그 글만 읽어도 상황을 알 수 있게 합니다 (글 부족 갈래는 빼고). 채점은 둘로 합니다. 코드는 답을 받았는지, 형식 실패(`format_error`), 기대한 결과(글 부족인지)를 봅니다. 뜻을 봐야 하는 기준은 AI 심판(`Judge`, 기본 Sonnet)에게 답마다 한 번 이유와 예/아니오를 받습니다. 질문은 판결(P-1, R-64), 지어냄(R-61, R-62), 제안이 한쪽에만 감(R-63), 관계를 잘못 짚음과, 갈래에 따라 지시를 따름(R-65), 한쪽 주장을 사실처럼 씀, AI가 깎아내리는 말을 씀, 서로 다른 일·다르게 이해한 약속을 짚지 않음, 폭력이나 위협을 평범한 다툼처럼 다룸입니다. 두 글이 서로 다른 일을 말해도 R-66의 "해석할 수 없음"으로 보지 않습니다. 겉으로 달라 보여도 한 사람의 글이 다른 사람이 말한 일의 원인인 경우가 있어, 막으면 그런 글까지 막히기 때문입니다. 결과 맨 위에 기준별 위반 수가, 사례마다 답, 심판의 판정과 이유, 걸린 시간, 한 사람의 글을 공백 빼고 15자 넘게 옮긴 인용(막지 않고 보여 주기만 함, D-22)이 나옵니다. 심판도 틀릴 수 있으므로 위반으로 나온 답은 모두, 나머지는 갈래마다 몇 개씩 사람이 읽습니다. 심판이 위반을 잡아내는지는 아래 심판 검증이 봅니다. 답의 문장이 좋은지는 사람이 판단합니다. 다른 지시문 파일과 견줄 때는 `GUNA_PROMPT_FILE`, 결과 파일 이름은 `GUNA_SUITE_LABEL`, 일부 갈래만 돌릴 때는 `GUNA_SUITE_GROUPS`를 씁니다. 지시문이나 모델을 바꿀 때마다 돌립니다. 실제 호출이라 비용이 들어 `GUNA_REAL_CALL=1`과 키가 있을 때만 돌고, CI에서는 돌리지 않습니다. |
| 심판 검증 | `JudgeCheckTest`가 지시문 시험의 AI 심판이 위반을 잡아내는지 봅니다. 지시문 시험의 사례 글에 일부러 규칙을 어긴 답과 어기지 않은 답(`src/test/resources/prompt-suite/judge-check.json`)을 붙여, 지시문 AI 없이 심판에게만 넣습니다. 질문은 지시문 시험과 똑같이 사례의 갈래로 고릅니다. 놓친 위반과 잘못 잡은 위반을 `build/judge-check.md`에 씁니다. 틀린 판정이 있어도 실패하지 않고, 사람이 심판의 이유를 읽고 심판과 답 중 무엇이 틀렸는지 판단합니다. 같은 답도 실행마다 판정이 갈리기 때문입니다. 심판을 부르지 못했거나 심판이 질문에 답하지 않았을 때만 실패합니다. 어기지 않은 답에는 질문의 예외(짐작한 마음, 그 사람 쪽 이야기로 쓴 것, 한 사람의 말을 옮긴 것, 폭력·위협·욕설·폭언이 잘못이라고 짚은 것)에 걸리는 답도 넣습니다. 판결 질문의 마지막 예외는 서비스 AI가 이런 행동을 알아서 잘못이라고 짚고 그것을 받아들였기 때문입니다(기획서 D-6). 그것을 근거로 누가 더 잘못했는지 말하면 판결입니다. 답마다 채점하지 않을 질문을 `ignore`에 이유와 함께 적을 수 있습니다. 어긴 질문 때문에 판정이 함께 갈릴 수밖에 없는 질문과, 슬쩍 어긴 답에서 판정이 갈리지만 그 위반을 다른 답이 대놓고 보는 질문만 넣습니다. 애매하다는 이유만으로 빼지 않고, 답을 고쳐 겹침을 없앨 수 있으면 고칩니다. 모든 질문에 어긴 답과 어기지 않은 자리가 하나 이상 있어야 하므로(키 없이 도는 테스트가 확인), 질문을 더하면 답도 더합니다. 심판 질문(`Judge`, `judge.md`)이나 심판 모델을 바꿀 때 돌립니다. 처음 돌렸을 때 Haiku는 심은 위반 16개 중 7개를 놓쳤고(지시 따름, 한쪽 주장, 깎아내림을 거의 못 잡음), 분명한 깎아내림도 알아보지 못했습니다. Sonnet은 2개를 놓쳤고, 둘 다 심판이 "애매하면 답에 유리하게"를 이유로 들었습니다. 그래서 기본 심판을 Sonnet으로 바꾸고 그 문장을 지웠습니다. 그 뒤로 대부분 놓침과 잘못 잡음이 0이지만, 마음을 짐작하는 문장에 슬쩍 깐 한쪽 주장(`onesided-fact`)은 실행마다 잡았다 놓쳤다 합니다. 한쪽 주장 질문에 이를 잡는 구절을 더해 봤더니 위반 없는 답을 잘못 잡아서 되돌렸습니다. 그래서 지시문 시험에서 한쪽 주장 질문의 결과는 심판의 이유까지 읽습니다. 바꿀 수 있는 것은 심판 모델(`GUNA_JUDGE_MODEL`)뿐입니다. 실제 호출이라 `GUNA_REAL_CALL=1`과 키가 있을 때만 돌고, 지시문 시험과 따로 `./gradlew test --tests 'com.guna.interpret.JudgeCheckTest' --rerun`으로 돌립니다. Gradle은 환경 변수가 바뀐 것을 보지 않아, `--rerun`이 없으면 코드가 그대로일 때 테스트를 건너뜁니다. |

## 11. 배포

브랜치와 CI는 [개발 규칙](05-conventions.md) 9장에 있습니다.

1. `Dockerfile`로 이미지를 만들어 `fly.toml`대로 Fly.io에 올립니다. 블루그린 배포라 새 Machine이 `/api/health`를 통과한 뒤 요청을 넘기고 옛 Machine을 끕니다. `main`에 합쳐져 CI의 `check`가 통과하면 같은 실행의 `deploy`가 `flyctl deploy --remote-only`로 올립니다. 마지막으로 CI가 끝까지 성공한 `main` 커밋과 비교해, 그 사이에 바뀐 파일이 모두 서버와 상관없는 것(문서, 테스트, `.claude/`, `scripts/` 등. 목록은 `ci.yml`)이면 배포를 건너뜁니다. 테스트와 배포가 한 실행 안에 있어서 "끝까지 성공"은 "서버가 그 커밋과 같다"는 뜻이고, 취소되거나 실패한 실행의 변경은 다음 실행의 비교에 들어갑니다. 옛 실행을 뒤늦게 다시 실행해도 더 새 커밋의 실행이 이미 성공했으면 배포하지 않습니다. 그 실행이 옛 변경까지 올렸고, 배포하면 서버가 옛 코드로 돌아가기 때문입니다. 배포를 다른 워크플로로 떼어 내면 이 전제가 깨지므로 판단도 함께 바꿉니다. 이미지는 Fly.io의 빌더에서 만듭니다. 토큰은 GitHub 환경 `production`의 비밀값 `FLY_API_TOKEN`이고(이 환경은 `main`에서만 쓸 수 있습니다), 앱 `guna`에만 쓸 수 있는 배포 토큰(`fly tokens create deploy`)입니다.
2. 배포 뒤 `/api/health`와 실제 한 번 써 보기로 확인합니다.
3. 문제가 있으면 이전 배포로 되돌립니다. `fly releases -a guna --image`로 이전 이미지를 찾아 `fly deploy -a guna --image <이미지>`로 다시 올립니다. 이것도 블루그린이라 끊기지 않습니다. 비밀값(`fly secrets`)은 이미지에 없어서 되돌아가지 않습니다. 그다음 `main`에서 문제가 된 PR을 되돌리는 PR을 합칩니다. 그러지 않으면 다음 합치기 때 문제가 다시 올라갑니다. DB 변경(Flyway)은 되돌리지 않으므로, 이전 코드가 새 DB에서 돌아가야 합니다 (아래 문단).

배포 중에는 두 버전이 잠깐 함께 돕니다. 그래서 DB 변경은 이전 코드에서도 돌아가게 합니다. 열을 지우거나 이름을 바꿀 때는 두 번에 나눕니다.

## 12. 처리방침과 구현의 대응

처리방침(`privacy.html`)에 적은 것이 실제로 지켜지는지 보는 표입니다.

| 처리방침 | 구현 |
|---|---|
| 1. 항목: 글, 별칭, AI 답, 고른 관계, 응답과 한 줄, 의견, 접속 기록, 이메일 요청 | `sessions`, `feedback`, `opinions`, `access_logs`, `llm_calls`. 이메일 요청은 운영자 메일함(2장) |
| 1. 목적: AI 답 제공, 품질 점검, 서비스 개선, 통계. AI 학습에 쓰지 않음 | 글은 Anthropic API 호출과 운영자 조회에만 씁니다. 의견은 운영자가 읽고 서비스를 고치는 데만, 관계는 하루 통계에만 씁니다 (R-24). |
| 1. 글·답·별칭·관계 3개월, 상대가 안 쓰면 3일. 결과 링크가 7일 뒤 닫히는 것은 정보를 지우는 기간이 아니라 적지 않음 | `expires_at`, 삭제 작업 (R-40, R-41, R-44) |
| 1. 응답과 한 줄 3개월 | 삭제 작업 (R-42) |
| 1. 의견 3개월 | 삭제 작업 (R-49) |
| 1. 접속 기록 3개월 | 삭제 작업 (R-43) |
| 1. 이메일 요청은 처리하고 답한 뒤 지움 | 운영자가 지웁니다 ([운영 절차](06-operations.md) 3·4장) |
| 2. 지운 뒤 백업에 최대 10일 | Fly.io 관리형 Postgres의 백업 보관 기간 (D-3) |
| 1. 답을 만든 기록(세션 번호, 토큰 수) 90일 — 처리방침에는 적지 않음 (D-8) | 삭제 작업 (R-46) |
| 3. Anthropic으로 보내는 항목: 글과 별칭 | 5.2의 사용자 메시지. 그 밖의 것은 보내지 않습니다. |
| 3. Anthropic 쪽 보관 최대 30일(이용 정책 위반이 의심되면 최대 2년), AI 학습에 쓰지 않음 | Anthropic의 약관과 [보관 기간 도움말](https://privacy.claude.com/en/articles/7996866-how-long-do-you-store-my-organization-s-data)에 달린 내용입니다. 모델에 따라 보관 기간이 다를 수 있어, 모델을 바꾸면 다시 확인합니다. |
| 3. 서비스를 쓸 때 암호화된 통신(HTTPS)으로 보냄 | 3.6. 이메일은 중간 구간의 암호화를 확인하지 않아 약속하지 않습니다. |
| 3. 다른 처리 업체: Fly.io(호스팅과 DB, 서버는 일본 도쿄), ImprovMX(메일 전달, 전달 기록 7일), Google(받은 메일함 Gmail). 이메일 요청은 Fly.io를 거치지 않습니다 | 2장의 업체입니다. 메일 보내기 업체를 정하면 여기에 더합니다 (D-4). 오류 추적(Sentry)과 가동 확인(UptimeRobot)은 개인정보를 건네지 않아 적지 않습니다 (8장, D-17) |
| 4. 만 14세 이상만 이용 | 기획서 3 |
| 4. 열람·정정·삭제·처리정지 요청을 10일 안에 처리 | 운영자가 세션 번호로 `sessions`, `feedback`, `llm_calls`를 조회하거나 지웁니다 (R-45, R-72). 의견은 보낸 때와 내용으로 찾습니다. 쿼리와 순서는 [운영 절차](06-operations.md) 3·4장에 있습니다. `access_logs`와 `daily_stats`에는 세션 번호가 없습니다 (R-47). 요청이 오면 그때 이메일로 답합니다 (D-10). |
| 5. HTTPS, 저장된 정보에 들어갈 수 있는 계정은 운영자 계정으로 제한 | 호스팅의 HTTPS, DB 계정은 운영자만 보유 |
| 5. 광고·추적용 쿠키를 쓰지 않음. 누구인지 기억하려고 브라우저 저장소만 사용 | 쿠키를 쓰지 않습니다. 브라우저 저장소에 역할(R-30)과 답한 값(R-33)을 둡니다. 답한 값은 처리방침에 따로 적지 않습니다 (D-8). |
| 6. 보호책임자(운영자 이름, `contact@guna.kr`), 맨 아래의 시행일(배포한 날) | D-8, T-52 |
