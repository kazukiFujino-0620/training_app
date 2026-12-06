package com.example.traning.coaching;

/** 指導メモ・けがの記録の変更の履歴の操作（機能見直し-1-#17: 修正・削除は履歴を残す）。 */
public enum RevisionAction {
  CREATE,
  UPDATE,
  DELETE;

  /** 指導メモの履歴の表示。 */
  public String noteLabel() {
    return switch (this) {
      case CREATE -> "作成";
      case UPDATE -> "編集";
      case DELETE -> "削除";
    };
  }

  /** けがの記録の履歴の表示。 */
  public String injuryLabel() {
    return switch (this) {
      case CREATE -> "記録";
      case UPDATE -> "修正";
      case DELETE -> "削除";
    };
  }

  static RevisionAction parse(String s) {
    try {
      return s == null ? UPDATE : valueOf(s);
    } catch (IllegalArgumentException e) {
      return UPDATE;
    }
  }
}
