package com.guna.interpret;

/** AI에게 보내는 사용자 메시지 (설계서 5.2의 틀). 관계는 있을 때만 한 줄 넣는다 (D-19). */
final class UserMessage {

  private UserMessage() {}

  static String of(Statements s) {
    String relation = s.relation() == null ? "" : "두 사람의 관계: " + s.relation() + "\n";
    return """
    A의 이름: %s
    B의 이름: %s
    %s
    <a_statement>
    %s
    </a_statement>

    <b_statement>
    %s
    </b_statement>\
    """
        .formatted(s.aName(), s.bName(), relation, s.aText(), s.bText());
  }
}
