package com.guna.feedback;

/**
 * A-05 요청.
 *
 * @param who {@code a} 또는 {@code b}
 * @param answer {@code yes} 또는 {@code no}
 * @param note 덧붙인 한 줄. 선택이고 300자에서 자른다 (R-06)
 */
public record FeedbackRequest(String who, String answer, String note) {}
