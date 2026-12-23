-- 의견 보내기 (F-16). 어느 세션에서 보냈는지는 남기지 않는다 (R-08).
CREATE TABLE opinions (
    id         bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE INDEX opinions_created_at_idx ON opinions (created_at);
