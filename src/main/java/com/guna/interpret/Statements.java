package com.guna.interpret;

/** AI에게 넘기는 두 사람의 별칭과 글. 로그에 남기지 않는다 (R-22). */
public record Statements(String aName, String aText, String bName, String bText) {

  @Override
  public String toString() {
    return "Statements[aText=" + aText.length() + "자, bText=" + bText.length() + "자]";
  }
}
