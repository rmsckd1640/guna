-- 설계서 3장. 한 번 적용하면 고치지 않는다. 바꿀 것이 있으면 V2를 만든다.
-- 시각은 모두 UTC timestamptz. 값과 기한은 자바(Clock, 설정 값)에서 계산해 넘긴다.
-- 외래 키는 걸지 않는다. 세션을 지울 때 삭제 작업이 관련 줄을 함께 지운다 (R-41).

CREATE TABLE sessions (
    id               text        PRIMARY KEY,
    state            text        NOT NULL CHECK (state IN ('waiting', 'generating', 'done', 'error')),
    a_name           text        NOT NULL,
    a_text           text        NOT NULL,
    relation         text        CHECK (relation IN ('couple', 'family', 'friend', 'coworker', 'other')),
    b_name           text,
    b_text           text,
    result_status    text        CHECK (result_status IN ('ok', 'insufficient')),
    a_feeling        text,
    b_feeling        text,
    suggestion       text,
    error_code       text        CHECK (error_code IN ('temporary', 'capacity')),
    created_at       timestamptz NOT NULL,
    b_submitted_at   timestamptz,
    generating_since timestamptz,
    generation       integer     NOT NULL DEFAULT 0,
    completed_at     timestamptz,
    expires_at       timestamptz NOT NULL,
    view_until       timestamptz NOT NULL
);

CREATE INDEX sessions_expires_at_idx ON sessions (expires_at);
-- 멈춘 생성 복구(설계서 5.4)가 1분마다 찾는다. 생성 중인 줄만 담는다.
CREATE INDEX sessions_generating_idx ON sessions (generating_since) WHERE state = 'generating';

CREATE TABLE feedback (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id text        NOT NULL,
    who        text        NOT NULL CHECK (who IN ('a', 'b')),
    answer     text        NOT NULL CHECK (answer IN ('yes', 'no')),
    note       text,
    created_at timestamptz NOT NULL,
    -- "같은 줄을 고친다"를 INSERT ... ON CONFLICT (session_id, who)로 하려면 필요하다.
    CONSTRAINT feedback_session_who_key UNIQUE (session_id, who)
);

CREATE INDEX feedback_created_at_idx ON feedback (created_at);

-- 글 내용은 넣지 않는다 (R-22, R-70).
CREATE TABLE llm_calls (
    id                 bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id         text        NOT NULL,
    model              text        NOT NULL,
    prompt_version     text        NOT NULL,
    -- 응답을 받지 못한 호출(연결 오류 등)은 토큰 수와 종료 사유가 비어 있다.
    input_tokens       integer,
    output_tokens      integer,
    cache_read_tokens  integer,
    cache_write_tokens integer,
    latency_ms         integer     NOT NULL,
    stop_reason        text,
    outcome            text        NOT NULL CHECK (outcome IN ('ok', 'insufficient', 'refusal', 'error')),
    created_at         timestamptz NOT NULL
);

CREATE INDEX llm_calls_session_id_idx ON llm_calls (session_id);
CREATE INDEX llm_calls_created_at_idx ON llm_calls (created_at);

-- 주소의 세션 번호는 {id}로 바꿔 저장한다 (R-47). 본문은 남기지 않는다.
CREATE TABLE access_logs (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    ip         text        NOT NULL,
    method     text        NOT NULL,
    path       text        NOT NULL,
    status     integer     NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE INDEX access_logs_created_at_idx ON access_logs (created_at);

-- 글 내용과 세션 번호는 넣지 않는다. 세션이 지워져도 숫자는 남는다.
-- INSERT ... ON CONFLICT (day) DO UPDATE로 넣어 두 번 돌아도 결과가 같다.
CREATE TABLE daily_stats (
    day                date    PRIMARY KEY,
    sessions_created   integer NOT NULL DEFAULT 0,
    b_submitted        integer NOT NULL DEFAULT 0,
    done_ok            integer NOT NULL DEFAULT 0,
    done_insufficient  integer NOT NULL DEFAULT 0,
    generation_errors  integer NOT NULL DEFAULT 0,
    generations        integer NOT NULL DEFAULT 0,
    fb_yes             integer NOT NULL DEFAULT 0,
    fb_no              integer NOT NULL DEFAULT 0,
    input_tokens       bigint  NOT NULL DEFAULT 0,
    output_tokens      bigint  NOT NULL DEFAULT 0,
    cache_read_tokens  bigint  NOT NULL DEFAULT 0,
    cache_write_tokens bigint  NOT NULL DEFAULT 0,
    model              text,
    -- 그날 만들어진 세션 수를 관계별로 센 값. 고르지 않은 것은 rel_none.
    rel_couple         integer NOT NULL DEFAULT 0,
    rel_family         integer NOT NULL DEFAULT 0,
    rel_friend         integer NOT NULL DEFAULT 0,
    rel_coworker       integer NOT NULL DEFAULT 0,
    rel_other          integer NOT NULL DEFAULT 0,
    rel_none           integer NOT NULL DEFAULT 0
);
