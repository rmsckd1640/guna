package com.guna.session;

import java.time.Instant;

/**
 * 상태 조회에 쓰는 세션 칸. 글과 관계는 읽지도 않는다 (R-20, R-24).
 *
 * @param createdAt 보관 기한을 계산할 때만 쓴다. 응답에는 넣지 않는다
 */
public record SessionRow(
    String id,
    String state,
    String aName,
    String bName,
    String resultStatus,
    String aFeeling,
    String bFeeling,
    String suggestion,
    String errorCode,
    Instant createdAt) {}
