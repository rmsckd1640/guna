package com.guna.ops;

import com.guna.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서버와 DB가 살아 있는지 알려 준다 (A-06). 비용이 생기지 않게 Anthropic은 부르지 않는다. */
@RestController
public class HealthController {

  private static final Logger log = LoggerFactory.getLogger(HealthController.class);

  private final JdbcClient jdbc;

  public HealthController(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @GetMapping("/api/health")
  public HealthResponse health() {
    try {
      jdbc.sql("SELECT 1").query(Integer.class).single();
    } catch (DataAccessException e) {
      log.warn("상태 확인에서 DB 조회 실패: {}", e.getClass().getName());
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ApiException.DEFAULT_DETAIL);
    }
    return new HealthResponse(true);
  }
}
