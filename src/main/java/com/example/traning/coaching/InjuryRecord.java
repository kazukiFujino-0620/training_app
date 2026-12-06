package com.example.traning.coaching;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;
import org.seasar.doma.Column;
import org.seasar.doma.Entity;
import org.seasar.doma.GeneratedValue;
import org.seasar.doma.GenerationType;
import org.seasar.doma.Id;
import org.seasar.doma.Table;

/**
 * けがの記録（機能見直し-1-#17）。日付・部位・状況・対応・医師の許可・復帰日。重症度・診断名は持たない。
 *
 * <p>状態は保存せず、復帰日が空か今日より後なら「対応中」、過ぎていれば「復帰済み」（{@link #isActive}）。
 */
@Entity
@Table(name = "injury_records")
@Data
public class InjuryRecord {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "member_user_id")
  private Long memberUserId;

  @Column(name = "injury_date")
  private LocalDate injuryDate;

  @Column(name = "body_part")
  private String bodyPart;

  @Column(name = "situation")
  private String situation;

  @Column(name = "response")
  private String response;

  /** {@link DoctorClearance}の名前。 */
  @Column(name = "doctor_clearance")
  private String doctorClearance;

  @Column(name = "clearance_date")
  private LocalDate clearanceDate;

  @Column(name = "return_date")
  private LocalDate returnDate;

  @Column(name = "created_by")
  private Long createdBy;

  @Column(name = "created_at")
  private LocalDateTime createdAt;

  @Column(name = "updated_by")
  private Long updatedBy;

  @Column(name = "updated_at")
  private LocalDateTime updatedAt;

  @Column(name = "deleted_by")
  private Long deletedBy;

  @Column(name = "deleted_at")
  private LocalDateTime deletedAt;

  /** 対応中か（復帰日が空、または今日より後）。 */
  public boolean isActive(LocalDate today) {
    return returnDate == null || returnDate.isAfter(today);
  }
}
