package com.guna.session;

import tools.jackson.databind.JsonNode;

/**
 * A-01 요청.
 *
 * @param relation 문자열이 아니어도 요청을 거절하지 않고 비운 것으로 다루려고 JSON 그대로 받는다 (R-07).
 */
public record CreateSessionRequest(String text, String name, JsonNode relation) {

  /** 관계 칸이 문자열이면 그 값, 아니면 {@code null}. */
  public String relationText() {
    return relation != null && relation.isString() ? relation.asString() : null;
  }
}
