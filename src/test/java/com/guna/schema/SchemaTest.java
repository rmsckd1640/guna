package com.guna.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.guna.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

// 테스트마다 되돌려서, 넣은 줄이 다른 테스트에 남지 않게 한다.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class SchemaTest {

  private static final Timestamp T = Timestamp.from(Instant.parse("2026-12-17T00:00:00Z"));

  @Autowired JdbcClient jdbc;

  @Test
  @DisplayName("Flyway가 V 파일을 적용해 여섯 테이블을 만든다")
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
            "sessions", "feedback", "llm_calls", "access_logs", "daily_stats", "opinions");
  }

  // 칸마다 허용 값을 모두 넣어 보고, 틀린 값 하나가 막히는지 본다.
  // V1은 합친 뒤 고칠 수 없으므로 값 목록의 오타를 여기서 잡는다.
  @ParameterizedTest(name = "{0}.{1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          sessions    | state         | waiting generating done error
          sessions    | relation      | couple family friend coworker other
          sessions    | result_status | ok insufficient
          sessions    | error_code    | temporary capacity
          feedback    | who           | a b
          feedback    | answer        | yes no
          llm_calls   | outcome       | ok insufficient refusal format_error error
          """)
  @DisplayName("값이 정해진 칸은 정해진 값만 받는다")
  void checkConstraints(String table, String column, String allowed) {
    for (String value : allowed.split(" ")) {
      insert(table, column, value);
    }
    assertThatThrownBy(() -> insert(table, column, "unknown"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @DisplayName("V 파일에 둔 인덱스가 모두 있다 (설계서 3.7의 기준)")
  void indexesExist() {
    var indexes =
        jdbc.sql("SELECT indexname FROM pg_indexes WHERE schemaname = 'public'")
            .query(String.class)
            .list();
    assertThat(indexes)
        .contains(
            "sessions_expires_at_idx",
            "sessions_generating_idx",
            "feedback_session_who_key",
            "feedback_created_at_idx",
            "opinions_created_at_idx",
            "llm_calls_session_id_idx",
            "llm_calls_created_at_idx",
            "access_logs_created_at_idx");

    // 부분 인덱스는 이름만으로는 모른다. 칸과 조건까지 본다.
    String generating =
        jdbc.sql("SELECT indexdef FROM pg_indexes WHERE indexname = 'sessions_generating_idx'")
            .query(String.class)
            .single();
    assertThat(generating)
        .contains("(generating_since)")
        .contains("WHERE (state = 'generating'::text)");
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

  // 한 칸만 바꿔 넣는다. 나머지 필수 칸은 허용되는 값으로 채운다.
  private void insert(String table, String column, String value) {
    var row = new java.util.LinkedHashMap<String, Object>();
    switch (table) {
      case "sessions" -> {
        row.put("id", "s-" + column + "-" + value);
        row.put("state", "waiting");
        row.put("a_name", "A");
        row.put("a_text", "글");
        row.put("created_at", T);
        row.put("expires_at", T);
        row.put("view_until", T);
      }
      case "feedback" -> {
        row.put("session_id", "f-" + column + "-" + value);
        row.put("who", "a");
        row.put("answer", "yes");
        row.put("created_at", T);
      }
      case "llm_calls" -> {
        row.put("session_id", "x");
        row.put("model", "m");
        row.put("prompt_version", "p");
        row.put("latency_ms", 1);
        row.put("outcome", "ok");
        row.put("created_at", T);
      }
      default -> throw new IllegalArgumentException(table);
    }
    row.put(column, value);
    String columns = String.join(", ", row.keySet());
    String params = String.join(", ", row.keySet().stream().map(k -> ":" + k).toList());
    var spec = jdbc.sql("INSERT INTO " + table + " (" + columns + ") VALUES (" + params + ")");
    for (var e : row.entrySet()) {
      spec = spec.param(e.getKey(), e.getValue());
    }
    spec.update();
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
