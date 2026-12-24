-- 관계 버튼을 네 개로 줄인다 (R-07). 지인(acquaintance)을 넣고 직장 동료(coworker)와 그 외(other)를 없앤다.
-- 없앤 값으로 저장된 세션은 관계를 고르지 않은 것으로 바꾼다.
ALTER TABLE sessions DROP CONSTRAINT sessions_relation_check;
UPDATE sessions SET relation = NULL WHERE relation IN ('coworker', 'other');
ALTER TABLE sessions ADD CONSTRAINT sessions_relation_check
    CHECK (relation IN ('couple', 'family', 'friend', 'acquaintance'));

ALTER TABLE daily_stats ADD COLUMN rel_acquaintance integer NOT NULL DEFAULT 0;
ALTER TABLE daily_stats DROP COLUMN rel_coworker;
ALTER TABLE daily_stats DROP COLUMN rel_other;
