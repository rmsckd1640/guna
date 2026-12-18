package com.guna.interpret;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * AI 답의 형식 (설계서 5.2). structured outputs가 이 record로 스키마를 만든다. 매번 같은 스키마를 보내야 프롬프트 캐시가 유지되므로 칸을 바꿀
 * 때는 지시문의 출력 형식도 함께 바꾼다.
 *
 * <p>두 사람의 마음은 안쪽 칸 없이 {@code a_feeling}, {@code b_feeling}으로 둔다. {@code "b": {"feeling": ...}}일 때
 * B의 마음 끝에 {@code </b>}, {@code }} 같은 글자가 붙는 형식 실패가 많았다 (T-35).
 *
 * @param status {@code ok} 또는 {@code insufficient}. 대소문자는 보장되지 않는다.
 * @param message {@code insufficient}일 때만 쓴다
 */
public record Answer(
    String status,
    String message,
    @JsonProperty("a_feeling") String aFeeling,
    @JsonProperty("b_feeling") String bFeeling,
    String suggestion) {}
