package com.guna.interpret;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** 실제로 AI를 부를 때마다 {@code llm_calls}에 한 줄을 남긴다 (R-70). 글 내용은 넣지 않는다 (R-22). */
@Repository
class CallLog {

  /** 응답을 받지 못한 호출은 토큰 수와 종료 사유가 {@code null}이다. */
  record Call(
      String sessionId,
      String model,
      String promptVersion,
      Long inputTokens,
      Long outputTokens,
      Long cacheReadTokens,
      Long cacheWriteTokens,
      long latencyMs,
      String stopReason,
      String outcome,
      Instant createdAt) {}

  private final JdbcClient jdbc;

  CallLog(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  void add(Call call) {
    jdbc.sql(
            """
            INSERT INTO llm_calls (session_id, model, prompt_version, input_tokens, output_tokens,
                cache_read_tokens, cache_write_tokens, latency_ms, stop_reason, outcome, created_at)
            VALUES (:sessionId, :model, :promptVersion, :inputTokens, :outputTokens,
                :cacheReadTokens, :cacheWriteTokens, :latencyMs, :stopReason, :outcome, :createdAt)
            """)
        .param("sessionId", call.sessionId())
        .param("model", call.model())
        .param("promptVersion", call.promptVersion())
        .param("inputTokens", call.inputTokens())
        .param("outputTokens", call.outputTokens())
        .param("cacheReadTokens", call.cacheReadTokens())
        .param("cacheWriteTokens", call.cacheWriteTokens())
        .param("latencyMs", Math.toIntExact(call.latencyMs()))
        .param("stopReason", call.stopReason())
        .param("outcome", call.outcome())
        .param("createdAt", Timestamp.from(call.createdAt()))
        .update();
  }
}
