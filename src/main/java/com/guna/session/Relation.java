package com.guna.session;

import java.util.Arrays;
import java.util.Optional;

/** A가 고른 관계 (R-07). 하루 통계에만 쓰고 AI에게 넘기지 않으며, 어떤 응답에도 넣지 않는다 (R-24). */
public enum Relation {
  COUPLE("couple"),
  FAMILY("family"),
  FRIEND("friend"),
  COWORKER("coworker"),
  OTHER("other");

  private final String value;

  Relation(String value) {
    this.value = value;
  }

  public String value() {
    return value;
  }

  /** 정해진 값이 아니면 비운 것으로 본다. 대소문자도 정확히 같아야 한다 (R-07). */
  public static Optional<Relation> from(String raw) {
    return Arrays.stream(values()).filter(r -> r.value.equals(raw)).findFirst();
  }
}
