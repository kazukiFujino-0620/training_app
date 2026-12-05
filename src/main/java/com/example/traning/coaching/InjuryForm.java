package com.example.traning.coaching;

import java.time.LocalDate;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

/** けがの記録の入力（機能見直し-1-#17 仮画面2）。診断名・重症度の欄は持たない。 */
@Data
public class InjuryForm {

  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
  private LocalDate injuryDate;

  private String bodyPart;

  private String situation;

  private String response;

  /** {@link DoctorClearance}の名前。 */
  private String doctorClearance = DoctorClearance.UNCONFIRMED.name();

  /** 許可日（医師の許可が「あり」のときだけ使う）。 */
  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
  private LocalDate clearanceDate;

  /** 復帰日（予定でも可）。 */
  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
  private LocalDate returnDate;

  static InjuryForm from(InjuryRecord r) {
    InjuryForm f = new InjuryForm();
    f.setInjuryDate(r.getInjuryDate());
    f.setBodyPart(r.getBodyPart());
    f.setSituation(r.getSituation());
    f.setResponse(r.getResponse());
    f.setDoctorClearance(r.getDoctorClearance());
    f.setClearanceDate(r.getClearanceDate());
    f.setReturnDate(r.getReturnDate());
    return f;
  }
}
