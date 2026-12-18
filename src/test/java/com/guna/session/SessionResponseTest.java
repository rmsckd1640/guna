package com.guna.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SessionResponseTest {

  private final JsonMapper json = new JsonMapper();
  private final SessionRow row =
      new SessionRow("id", "waiting", "A", null, null, null, null, null, null, null);

  @Test
  @DisplayName("예시 결과 모드가 아니면 mock 칸을 넣지 않는다 (설계서 4.2)")
  void noMockField() {
    String body = json.writeValueAsString(SessionResponse.from(row, false));
    assertThat(json.readTree(body).has("mock")).isFalse();
    assertThat(json.readTree(body).has("result")).isTrue();
  }

  @Test
  @DisplayName("예시 결과 모드면 mock이 true다")
  void mockField() {
    String body = json.writeValueAsString(SessionResponse.from(row, true));
    assertThat(json.readTree(body).get("mock").asBoolean()).isTrue();
  }
}
