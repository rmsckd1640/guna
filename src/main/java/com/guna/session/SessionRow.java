package com.guna.session;

/** 상태 조회에 쓰는 세션 칸. 글과 관계는 읽지도 않는다 (R-20, R-24). */
public record SessionRow(
    String id,
    String state,
    String aName,
    String bName,
    String resultStatus,
    String aFeeling,
    String bFeeling,
    String suggestion,
    String errorCode) {}
