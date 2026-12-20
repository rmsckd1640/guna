package com.guna.ops;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.guna.common.ApiExceptionHandler;
import com.guna.common.HstsProperties;
import com.guna.common.ResponseHeadersFilter;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HealthDbDownTest {

  @Test
  @DisplayName("DB에 닿지 않으면 503 오류 응답에 한국어 문장을 준다")
  void dbDown() throws Exception {
    // 아무것도 듣지 않는 포트라 연결이 바로 거절된다. 가짜 객체 없이 실제 실패를 만든다.
    var unreachable = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:1/none", "x", "x");
    MockMvc mvc =
        MockMvcBuilders.standaloneSetup(new HealthController(JdbcClient.create(unreachable)))
            .setControllerAdvice(new ApiExceptionHandler())
            .addFilters(new ResponseHeadersFilter(new HstsProperties(Duration.ZERO)))
            .build();

    mvc.perform(get("/api/health"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(503))
        .andExpect(jsonPath("$.detail").value("잠시 문제가 생겼어요. 잠시 뒤 다시 시도해주세요."))
        .andExpect(jsonPath("$.instance").doesNotExist())
        .andExpect(header().string("Cache-Control", "no-store"));
  }
}
