package com.guna.interpret;

/**
 * AI에게 넘기는 두 사람의 별칭, 글, 관계. 로그에 남기지 않는다 (R-22).
 *
 * @param relation AI에게 알리는 관계 이름(예: {@code 친구}). 고르지 않았거나 "그 외"면 {@code null}
 */
public record Statements(String aName, String aText, String bName, String bText, String relation) {

  @Override
  public String toString() {
    return "Statements[aText=" + length(aText) + "자, bText=" + length(bText) + "자]";
  }

  private static String length(String text) {
    return text == null ? "null" : String.valueOf(text.length());
  }
}
