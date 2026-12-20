package com.guna.interpret;

/** AI에게 보내는 사용자 메시지 (설계서 5.2의 틀). 관계는 보내지 않는다 (D-19). */
final class UserMessage {

  private UserMessage() {}

  static String of(Statements s) {
    return """
    A의 이름: %s
    B의 이름: %s

    <a_statement>
    %s
    </a_statement>

    <b_statement>
    %s
    </b_statement>\
    """
        .formatted(s.aName(), s.bName(), s.aText(), s.bText());
  }
}
