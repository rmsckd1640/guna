package com.guna.session;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * 세션 번호를 만든다. 링크를 아는 사람은 결과를 볼 수 있으므로 추측할 수 없어야 한다 (설계서 3.1).
 *
 * <p>12바이트(96비트)라 겹칠 걱정은 하지 않는다.
 */
@Component
public class SessionIds {

  private static final int BYTES = 12;

  private final SecureRandom random = new SecureRandom();
  private final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();

  public String next() {
    byte[] bytes = new byte[BYTES];
    random.nextBytes(bytes);
    return encoder.encodeToString(bytes);
  }
}
