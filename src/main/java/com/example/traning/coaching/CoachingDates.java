package com.example.traning.coaching;

import java.time.LocalDate;

/** 指導メモ・けがの記録の日付の表示。今年は「11/24」、それ以外は「2025/11/24」（年をまたぐ記録を取り違えないため）。 */
final class CoachingDates {

  private CoachingDates() {}

  static String label(LocalDate date, LocalDate today) {
    if (date == null) return "";
    String md = date.getMonthValue() + "/" + date.getDayOfMonth();
    return date.getYear() == today.getYear() ? md : date.getYear() + "/" + md;
  }

  static String name(String name) {
    return name == null || name.isBlank() ? "スタッフ" : name;
  }
}
