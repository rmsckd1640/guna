package com.guna.session;

import java.util.Arrays;
import java.util.Optional;

/** A가 고른 관계 (R-07). AI에게만 넘기고 어떤 응답에도 넣지 않는다 (R-24). */
public enum Relation {
  COUPLE("couple", "연인·부부"),
  FAMILY("family", "가족"),
  FRIEND("friend", "친구"),
  COWORKER("coworker", "직장 동료"),
  OTHER("other", null);

  private final String value;
  private final String label;

  Relation(String value, String label) {
    this.value = value;
    this.label = label;
  }

  public String value() {
    return value;
  }

  /** AI에게 넘기는 이름 (D-19). "그 외"는 관계를 알려 주지 않으므로 넘기지 않아 빈 값이다. */
  public Optional<String> label() {
    return Optional.ofNullable(label);
  }

  /** 정해진 값이 아니면 비운 것으로 본다. 대소문자도 정확히 같아야 한다 (R-07). */
  public static Optional<Relation> from(String raw) {
    return Arrays.stream(values()).filter(r -> r.value.equals(raw)).findFirst();
  }
}
