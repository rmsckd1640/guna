package com.guna.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.guna.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class SchemaTest {

  private static final Timestamp T = Timestamp.from(Instant.parse("2026-12-17T00:00:00Z"));

  @Autowired JdbcClient jdbc;

  @Test
  @DisplayName("Flyway가 V1을 적용해 다섯 테이블을 만든다")
  void tablesExist() {
    var tables =
        jdbc.sql(
                """
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                """)
            .query(String.class)
            .list();
    assertThat(tables)
        .containsExactlyInAnyOrder(
            "sessions", "feedback", "llm_calls", "access_logs", "daily_stats");
  }

  @Test
  @DisplayName("정해진 값이 아닌 상태는 DB가 막는다")
  void stateCheck() {
    assertThatThrownBy(() -> insertSession("check-state", "unknown"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @DisplayName("새 세션의 generation은 0에서 시작한다")
  void generationStartsAtZero() {
    insertSession("gen-zero", "waiting");
    Integer generation =
        jdbc.sql("SELECT generation FROM sessions WHERE id = ?")
            .param("gen-zero")
            .query(Integer.class)
            .single();
    assertThat(generation).isZero();
  }

  @Test
  @DisplayName("같은 사람의 응답을 다시 보내면 줄이 늘지 않고 고쳐진다")
  void feedbackUpsert() {
    String upsert =
        """
        INSERT INTO feedback (session_id, who, answer, note, created_at)
        VALUES (:sessionId, 'a', :answer, NULL, :createdAt)
        ON CONFLICT (session_id, who) DO UPDATE SET answer = EXCLUDED.answer
        """;
    jdbc.sql(upsert)
        .param("sessionId", "fb-upsert")
        .param("answer", "yes")
        .param("createdAt", T)
        .update();
    jdbc.sql(upsert)
        .param("sessionId", "fb-upsert")
        .param("answer", "no")
        .param("createdAt", T)
        .update();

    var answers =
        jdbc.sql("SELECT answer FROM feedback WHERE session_id = ?")
            .param("fb-upsert")
            .query(String.class)
            .list();
    assertThat(answers).containsExactly("no");
  }

  private void insertSession(String id, String state) {
    jdbc.sql(
            """
            INSERT INTO sessions (id, state, a_name, a_text, created_at, expires_at, view_until)
            VALUES (:id, :state, 'A', '글', :t, :t, :t)
            """)
        .param("id", id)
        .param("state", state)
        .param("t", T)
        .update();
  }
}
