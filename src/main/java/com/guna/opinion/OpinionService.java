package com.guna.opinion;

import com.guna.session.InputRules;
import java.time.Clock;
import org.springframework.stereotype.Service;

/** 의견 보내기 (F-16). */
@Service
public class OpinionService {

  private final OpinionRepository opinions;
  private final InputRules rules;
  private final Clock clock;

  public OpinionService(OpinionRepository opinions, InputRules rules, Clock clock) {
    this.opinions = opinions;
    this.rules = rules;
    this.clock = clock;
  }

  /** A-07. 의견과 보낸 시각만 저장한다 (R-08). */
  public void save(String rawText) {
    opinions.insert(rules.opinion(rawText), clock.instant());
  }
}
