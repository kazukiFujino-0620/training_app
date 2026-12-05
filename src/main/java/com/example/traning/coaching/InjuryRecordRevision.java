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

/** けがの記録の変更の履歴（記録・修正・削除のたびに、その時点の内容を1行）。 */
@Entity
@Table(name = "injury_record_revisions")
@Data
public class InjuryRecordRevision {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "injury_record_id")
  private Long injuryRecordId;

  /** {@link RevisionAction}の名前。 */
  @Column(name = "action")
  private String action;

  @Column(name = "injury_date")
  private LocalDate injuryDate;

  @Column(name = "body_part")
  private String bodyPart;

  @Column(name = "situation")
  private String situation;

  @Column(name = "response")
  private String response;

  @Column(name = "doctor_clearance")
  private String doctorClearance;

  @Column(name = "clearance_date")
  private LocalDate clearanceDate;

  @Column(name = "return_date")
  private LocalDate returnDate;

  @Column(name = "acted_by")
  private Long actedBy;

  @Column(name = "acted_at")
  private LocalDateTime actedAt;

  /** 操作した人の名前（表示用）。 */
  @Column(name = "acted_by_name", insertable = false, updatable = false)
  private String actedByName;

  static InjuryRecordRevision of(
      InjuryRecord r, RevisionAction action, Long actedBy, LocalDateTime at) {
    InjuryRecordRevision rev = new InjuryRecordRevision();
    rev.setInjuryRecordId(r.getId());
    rev.setAction(action.name());
    rev.setInjuryDate(r.getInjuryDate());
    rev.setBodyPart(r.getBodyPart());
    rev.setSituation(r.getSituation());
    rev.setResponse(r.getResponse());
    rev.setDoctorClearance(r.getDoctorClearance());
    rev.setClearanceDate(r.getClearanceDate());
    rev.setReturnDate(r.getReturnDate());
    rev.setActedBy(actedBy);
    rev.setActedAt(at);
    return rev;
  }
}
