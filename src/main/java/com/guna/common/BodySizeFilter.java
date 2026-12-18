package com.guna.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청 본문이 설정 크기를 넘으면 {@code 413}으로 답한다. 스프링에는 JSON 본문 크기를 막는 설정이 없다.
 *
 * <p>{@code Content-Length} 없이 나눠 보내는 요청도 있어서, 한도까지만 읽어 보고 넘으면 막는다. 본문을 한도 없이 읽는 스프링 필터({@code
 * FormContentFilter})보다 먼저, 헤더 필터, 접속 기록 필터, 요청 횟수 제한 필터 다음에 돈다. 접속 기록이 {@code 413}도 남기고, 본문이 너무 큰
 * 요청도 횟수에 세기 위해서다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class BodySizeFilter extends OncePerRequestFilter {

  private final int max;
  private final ProblemWriter problems;

  public BodySizeFilter(InputLimits limits, ProblemWriter problems) {
    this.max = Math.toIntExact(limits.bodyMax().toBytes());
    this.problems = problems;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (request.getContentLengthLong() > max) {
      tooLarge(response);
      return;
    }
    byte[] body = request.getInputStream().readNBytes(max + 1);
    if (body.length > max) {
      tooLarge(response);
      return;
    }
    chain.doFilter(new CachedBody(request, body), response);
  }

  private void tooLarge(HttpServletResponse response) throws IOException {
    problems.write(response, HttpStatus.CONTENT_TOO_LARGE, ApiException.DEFAULT_DETAIL);
  }

  private static final class CachedBody extends HttpServletRequestWrapper {

    private final byte[] body;

    CachedBody(HttpServletRequest request, byte[] body) {
      super(request);
      this.body = body;
    }

    @Override
    public ServletInputStream getInputStream() {
      ByteArrayInputStream in = new ByteArrayInputStream(body);
      return new ServletInputStream() {
        @Override
        public int read() {
          return in.read();
        }

        @Override
        public int read(byte[] b, int off, int len) {
          return in.read(b, off, len);
        }

        @Override
        public boolean isFinished() {
          return in.available() == 0;
        }

        @Override
        public boolean isReady() {
          return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
          throw new UnsupportedOperationException();
        }
      };
    }

    @Override
    public BufferedReader getReader() {
      String encoding = getCharacterEncoding();
      return new BufferedReader(
          new InputStreamReader(
              getInputStream(),
              encoding == null
                  ? StandardCharsets.UTF_8
                  : java.nio.charset.Charset.forName(encoding)));
    }

    @Override
    public int getContentLength() {
      return body.length;
    }

    @Override
    public long getContentLengthLong() {
      return body.length;
    }
  }
}
