package com.example.traning.coaching;

import com.example.traning.dao.UserDao;
import com.example.traning.health.HealthInfoAccessPolicy;
import com.example.traning.organization.GymSettingService;
import com.example.traning.organization.MemberAccessPolicy;
import com.example.traning.user.User;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * けがの記録（機能見直し-1-#17）。
 *
 * <ul>
 *   <li>けがの記録を使う設定の店舗の会員だけ（{@link GymSettingService#isInjuryLogEnabled}。使わない設定にしてもデータは残す）
 *   <li>見る・書けるのは、指導メモを見られる人（今の担当トレーナー・担当範囲の管理者）のうち、健康に関わる情報を見られる人 （{@link HealthInfoAccessPolicy}:
 *       担当トレーナーは常に、管理者はジムの設定が「見られる」の場合だけ。管理者の閲覧は監査ログに記録）
 *   <li>重症度・診断名は持たない。復帰日が空か今日より後なら「対応中」、過ぎていれば「復帰済み」
 *   <li>修正・削除は履歴を残す（削除は論理削除、内容は {@code injury_record_revisions} に残る）
 * </ul>
 */
@Service
public class InjuryRecordService {

  public static final int BODY_PART_MAX_LENGTH = 50;
  public static final int SITUATION_MAX_LENGTH = 200;
  public static final int RESPONSE_MAX_LENGTH = 200;

  /** 監査ログ（健康に関わる情報の閲覧）に残す情報の種類。 */
  static final String AUDIT_TARGET = "injury_records";

  private final InjuryRecordDao injuryRecordDao;
  private final UserDao userDao;
  private final MemberAccessPolicy memberAccessPolicy;
  private final HealthInfoAccessPolicy healthInfoAccessPolicy;
  private final GymSettingService gymSettingService;

  public InjuryRecordService(
      InjuryRecordDao injuryRecordDao,
      UserDao userDao,
      MemberAccessPolicy memberAccessPolicy,
      HealthInfoAccessPolicy healthInfoAccessPolicy,
      GymSettingService gymSettingService) {
    this.injuryRecordDao = injuryRecordDao;
    this.userDao = userDao;
    this.memberAccessPolicy = memberAccessPolicy;
    this.healthInfoAccessPolicy = healthInfoAccessPolicy;
    this.gymSettingService = gymSettingService;
  }

  // ===================== 表示データ =====================

  /**
   * 表の1行。
   *
   * @param clearanceLabel 例: 「あり（11/17）」「なし」「未確認」
   * @param returnLabel 例: 「12/1（予定）」「8/9」。未定は「—」
   * @param edited 修正したことがあるか
   */
  public record InjuryRow(
      Long id,
      String dateLabel,
      String bodyPart,
      String situation,
      String response,
      String clearanceLabel,
      String returnLabel,
      boolean active,
      boolean edited) {

    public String statusLabel() {
      return active ? "対応中" : "復帰済み";
    }
  }

  /** 会員詳細の「けがの記録」カード。 */
  public record InjuryView(List<InjuryRow> rows) {}

  /** 変更の履歴の1行（その時点の内容）。例: label「11/19 山本 修正」。 */
  public record RevisionView(String label, String summary) {}

  /** 会員詳細にけがの記録のカードを出してよいか。 */
  public boolean canAccess(User viewer, User member) {
    return member != null
        && member.getDeletedAt() == null
        && memberAccessPolicy.isResponsibleStaff(viewer, member)
        && gymSettingService.isInjuryLogEnabled(member.getOrganizationId())
        && healthInfoAccessPolicy.canView(viewer, member);
  }

  /**
   * 会員詳細の「けがの記録」カード。管理者がジムの設定にもとづいて見る場合は監査ログに記録する。
   *
   * <p>監査ログを書き込むため読み取り専用のトランザクションにしない。
   *
   * @throws ResponseStatusException 見られない会員は403
   */
  @Transactional
  public InjuryView view(User viewer, User member, LocalDate today) {
    requireAccessAndRecord(viewer, member);
    List<InjuryRow> rows =
        injuryRecordDao.selectActiveByMember(member.getUserId().longValue()).stream()
            .map(r -> row(r, today))
            .toList();
    return new InjuryView(rows);
  }

  static InjuryRow row(InjuryRecord r, LocalDate today) {
    return new InjuryRow(
        r.getId(),
        CoachingDates.label(r.getInjuryDate(), today),
        r.getBodyPart(),
        r.getSituation(),
        r.getResponse(),
        clearanceLabel(r.getDoctorClearance(), r.getClearanceDate(), today),
        returnLabel(r.getReturnDate(), today),
        r.isActive(today),
        r.getUpdatedAt() != null);
  }

  static String clearanceLabel(String clearance, LocalDate clearanceDate, LocalDate today) {
    DoctorClearance c = DoctorClearance.parse(clearance);
    if (c == null) c = DoctorClearance.UNCONFIRMED;
    if (c == DoctorClearance.GRANTED && clearanceDate != null) {
      return c.label() + "（" + CoachingDates.label(clearanceDate, today) + "）";
    }
    return c.label();
  }

  static String returnLabel(LocalDate returnDate, LocalDate today) {
    if (returnDate == null) return "—";
    String label = CoachingDates.label(returnDate, today);
    return returnDate.isAfter(today) ? label + "（予定）" : label;
  }

  /** 編集画面の入力の初期値（今の内容）。管理者の閲覧は監査ログに記録する（読み取り専用にしない）。 */
  @Transactional
  public InjuryForm formFor(User viewer, Long memberId, Long recordId) {
    User member = loadMember(memberId);
    requireAccessAndRecord(viewer, member);
    return InjuryForm.from(loadRecord(memberId, recordId));
  }

  /** 編集画面の「変更の履歴」（新しい順）。 */
  @Transactional(readOnly = true)
  public List<RevisionView> revisions(User viewer, Long memberId, Long recordId, LocalDate today) {
    User member = loadMember(memberId);
    requireAccess(viewer, member);
    loadRecord(memberId, recordId);
    return injuryRecordDao.selectRevisionsByRecord(recordId).stream()
        .map(
            r ->
                new RevisionView(
                    CoachingDates.label(r.getActedAt().toLocalDate(), today)
                        + " "
                        + CoachingDates.name(r.getActedByName())
                        + " "
                        + RevisionAction.parse(r.getAction()).injuryLabel(),
                    summary(r, today)))
        .toList();
  }

  /** 例: 「11/10・右肩・ベンチプレス中に痛み・対応: 肩の種目を中止・医師の許可: あり（11/17）・復帰日: 12/1（予定）」。 */
  static String summary(InjuryRecordRevision r, LocalDate today) {
    StringBuilder sb = new StringBuilder();
    sb.append(CoachingDates.label(r.getInjuryDate(), today))
        .append("・")
        .append(r.getBodyPart())
        .append("・")
        .append(r.getSituation());
    if (r.getResponse() != null && !r.getResponse().isBlank()) {
      sb.append("・対応: ").append(r.getResponse());
    }
    sb.append("・医師の許可: ")
        .append(clearanceLabel(r.getDoctorClearance(), r.getClearanceDate(), today));
    sb.append("・復帰日: ").append(returnLabel(r.getReturnDate(), today));
    return sb.toString();
  }

  // ===================== 更新 =====================

  /** 記録する。 */
  @Transactional
  public Long create(
      User viewer, Long memberId, InjuryForm form, LocalDate today, LocalDateTime now) {
    User member = loadMember(memberId);
    requireAccess(viewer, member);
    InjuryRecord r = new InjuryRecord();
    r.setMemberUserId(memberId);
    apply(r, form, today);
    r.setCreatedBy(viewer.getUserId().longValue());
    r.setCreatedAt(now);
    injuryRecordDao.insert(r);
    injuryRecordDao.insertRevision(
        InjuryRecordRevision.of(r, RevisionAction.CREATE, viewer.getUserId().longValue(), now));
    return r.getId();
  }

  /** 修正する（見られる人なら誰でも）。 */
  @Transactional
  public void update(
      User viewer,
      Long memberId,
      Long recordId,
      InjuryForm form,
      LocalDate today,
      LocalDateTime now) {
    User member = loadMember(memberId);
    requireAccess(viewer, member);
    InjuryRecord r = loadRecord(memberId, recordId);
    InjuryForm before = InjuryForm.from(r);
    apply(r, form, today);
    if (before.equals(InjuryForm.from(r))) return; // 変更なし
    r.setUpdatedBy(viewer.getUserId().longValue());
    r.setUpdatedAt(now);
    injuryRecordDao.update(r);
    injuryRecordDao.insertRevision(
        InjuryRecordRevision.of(r, RevisionAction.UPDATE, viewer.getUserId().longValue(), now));
  }

  /** 削除する（論理削除で、内容は履歴に残る）。 */
  @Transactional
  public void delete(User viewer, Long memberId, Long recordId, LocalDateTime now) {
    User member = loadMember(memberId);
    requireAccess(viewer, member);
    InjuryRecord r = loadRecord(memberId, recordId);
    r.setDeletedBy(viewer.getUserId().longValue());
    r.setDeletedAt(now);
    injuryRecordDao.update(r);
    injuryRecordDao.insertRevision(
        InjuryRecordRevision.of(r, RevisionAction.DELETE, viewer.getUserId().longValue(), now));
  }

  // ===================== 担当会員の一覧（#12） =====================

  /** 対応中のけがの記録（会員ごと、日付の新しい順）。けがの記録を使う店舗の会員だけ。閲覧可否（理由の文言を出すか）は呼び出し側で判定する。 */
  @Transactional(readOnly = true)
  public Map<Long, List<InjuryRecord>> ongoingForFollow(List<User> members, LocalDate today) {
    Map<Long, List<InjuryRecord>> result = new HashMap<>();
    if (members == null || members.isEmpty()) return result;
    Set<Long> enabledOrgs =
        gymSettingService.injuryLogEnabledOrganizationIds(
            members.stream().map(User::getOrganizationId).filter(Objects::nonNull).toList());
    List<Long> ids =
        members.stream()
            .filter(
                m -> m.getOrganizationId() != null && enabledOrgs.contains(m.getOrganizationId()))
            .map(m -> m.getUserId().longValue())
            .toList();
    if (ids.isEmpty()) return result;
    for (InjuryRecord r : injuryRecordDao.selectOngoingByMemberIds(ids, today)) {
      result.computeIfAbsent(r.getMemberUserId(), k -> new ArrayList<>()).add(r);
    }
    return result;
  }

  // ===================== 内部 =====================

  private User loadMember(Long memberId) {
    return memberId == null ? null : userDao.selectById(memberId.intValue());
  }

  private void requireAccess(User viewer, User member) {
    if (!canAccess(viewer, member)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "この会員のけがの記録を見る権限がありません");
    }
  }

  private void requireAccessAndRecord(User viewer, User member) {
    requireAccess(viewer, member);
    healthInfoAccessPolicy.requireViewAndRecord(viewer, member, AUDIT_TARGET);
  }

  private InjuryRecord loadRecord(Long memberId, Long recordId) {
    return injuryRecordDao
        .selectActiveById(recordId)
        .filter(r -> memberId.equals(r.getMemberUserId()))
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "けがの記録が見つかりません"));
  }

  /** 入力を検証して記録に写す。誤りは IllegalArgumentException（画面にそのまま出す文言）。 */
  static void apply(InjuryRecord r, InjuryForm form, LocalDate today) {
    if (form.getInjuryDate() == null) {
      throw new IllegalArgumentException("日付を入力してください");
    }
    if (form.getInjuryDate().isAfter(today)) {
      throw new IllegalArgumentException("日付は今日以前を選んでください");
    }
    String bodyPart = required(form.getBodyPart(), "部位", BODY_PART_MAX_LENGTH);
    String situation = required(form.getSituation(), "状況", SITUATION_MAX_LENGTH);
    String response = optional(form.getResponse(), "対応", RESPONSE_MAX_LENGTH);
    DoctorClearance clearance = DoctorClearance.parse(form.getDoctorClearance());
    if (clearance == null) {
      throw new IllegalArgumentException("医師の許可を選んでください");
    }
    LocalDate clearanceDate = clearance == DoctorClearance.GRANTED ? form.getClearanceDate() : null;
    if (form.getReturnDate() != null && form.getReturnDate().isBefore(form.getInjuryDate())) {
      throw new IllegalArgumentException("復帰日は日付以降を選んでください");
    }
    r.setInjuryDate(form.getInjuryDate());
    r.setBodyPart(bodyPart);
    r.setSituation(situation);
    r.setResponse(response);
    r.setDoctorClearance(clearance.name());
    r.setClearanceDate(clearanceDate);
    r.setReturnDate(form.getReturnDate());
  }

  private static String required(String value, String label, int max) {
    String v = optional(value, label, max);
    if (v == null) {
      throw new IllegalArgumentException(label + "を入力してください");
    }
    return v;
  }

  private static String optional(String value, String label, int max) {
    String v = value == null ? "" : value.strip();
    if (v.isEmpty()) return null;
    if (v.codePointCount(0, v.length()) > max) {
      throw new IllegalArgumentException(label + "は" + max + "文字までで入力してください");
    }
    return v;
  }
}
