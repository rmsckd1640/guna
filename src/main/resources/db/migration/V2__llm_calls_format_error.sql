-- 형식 실패(칸 안에 괄호·태그가 섞임, JSON이 깨짐, status가 정해진 값이 아님)를 다른 실패와 나눠 센다 (설계서 3.3, 5.3).
ALTER TABLE llm_calls DROP CONSTRAINT llm_calls_outcome_check;
ALTER TABLE llm_calls ADD CONSTRAINT llm_calls_outcome_check
    CHECK (outcome IN ('ok', 'insufficient', 'refusal', 'format_error', 'error'));
