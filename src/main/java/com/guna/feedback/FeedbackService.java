package com.guna.feedback;

import com.guna.common.ApiException;
import com.guna.session.InputRules;
import com.guna.session.SessionRepository;
import com.guna.session.SessionService;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** "내 마음과 맞나요?" 응답 (F-08). */
@Service
public class FeedbackService {

  private static final Set<String> WHO = Set.of("a", "b");
  private static final Set<String> ANSWERS = Set.of("yes", "no");

  private final FeedbackRepository feedback;
  private final SessionRepository sessions;
  private final InputRules rules;
  private final Clock clock;

  public FeedbackService(
      FeedbackRepository feedback, SessionRepository sessions, InputRules rules, Clock clock) {
    this.feedback = feedback;
    this.sessions = sessions;
    this.rules = rules;
    this.clock = clock;
  }

  /** A-05. 오류는 404, 값(400), 409 순서로 확인한다. A-03과 같은 순서다. */
  public void save(String sessionId, String who, String answer, String rawNote) {
    if (sessions.findOpen(sessionId, clock.instant()).isEmpty()) {
      throw notFound();
    }
    // Set.of의 contains는 null에 예외를 던지므로 먼저 본다.
    if (who == null || answer == null || !WHO.contains(who) || !ANSWERS.contains(answer)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, ApiException.DEFAULT_DETAIL);
    }
    Instant now = clock.instant();
    if (!feedback.upsert(sessionId, who, answer, rules.note(rawNote), now)) {
      // 넣지 못했으면 그사이 기한이 지났는지, 결과가 정상이 아닌지 다시 본다.
      throw sessions.findOpen(sessionId, now).isPresent()
          ? new ApiException(HttpStatus.CONFLICT, ApiException.DEFAULT_DETAIL)
          : notFound();
    }
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, SessionService.NOT_FOUND);
  }
}
