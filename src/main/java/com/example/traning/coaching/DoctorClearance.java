package com.example.traning.coaching;

/** けがの記録の「医師の許可」（機能見直し-1-#17 仮画面2）。 */
public enum DoctorClearance {
  UNCONFIRMED("未確認"),
  GRANTED("あり"),
  NOT_GRANTED("なし");

  private final String label;

  DoctorClearance(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  /** 不明な値はnull。 */
  public static DoctorClearance parse(String s) {
    if (s == null) return null;
    try {
      return valueOf(s);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
