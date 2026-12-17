package com.guna.interpret;

/**
 * AI 답의 형식 (설계서 5.2). structured outputs가 이 record로 스키마를 만든다. 매번 같은 스키마를 보내야 프롬프트 캐시가 유지되므로 칸을 바꿀
 * 때는 지시문의 출력 형식도 함께 바꾼다.
 *
 * @param status {@code ok} 또는 {@code insufficient}. 대소문자는 보장되지 않는다.
 * @param message {@code insufficient}일 때만 쓴다
 */
public record Answer(String status, String message, Side a, Side b, String suggestion) {

  /** 한 사람의 마음. */
  public record Side(String feeling) {}
}
