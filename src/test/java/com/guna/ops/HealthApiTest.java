package com.guna.ops;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.guna.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class HealthApiTest {

  @Autowired MockMvc mvc;

  @Test
  @DisplayName("DB에 닿으면 200과 ok true를 주고 저장하지 않게 한다")
  void healthy() throws Exception {
    mvc.perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true))
        .andExpect(header().string("Cache-Control", "no-store"));
  }

  @Test
  @DisplayName("알 수 없는 API 주소는 404 오류 응답에 한국어 문장을 준다")
  void unknownApi() throws Exception {
    mvc.perform(get("/api/nothing"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.detail").value("요청을 처리하지 못했어요."))
        .andExpect(jsonPath("$.instance").doesNotExist())
        .andExpect(header().string("Cache-Control", "no-store"));
  }
}
