package com.example.traning.coaching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.traning.audit.AuditLogService;
import com.example.traning.coaching.InjuryRecordService.InjuryRow;
import com.example.traning.coaching.InjuryRecordService.InjuryView;
import com.example.traning.dao.UserDao;
import com.example.traning.health.HealthInfoAccessPolicy;
import com.example.traning.organization.GymSettingService;
import com.example.traning.organization.MemberAccessPolicy;
import com.example.traning.organization.Organization;
import com.example.traning.organization.OrganizationDao;
import com.example.traning.organization.OrganizationScopeResolver;
import com.example.traning.organization.UserStoreAccessDao;
import com.example.traning.user.User;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 機能見直し-1-#17: けがの記録（使う店舗だけ、管理者はジムの設定に従い監査ログ、状態、履歴、入力の検証、#12用の対応中の記録）。
 *
 * <p>見られる人の判定は実物の {@link MemberAccessPolicy}・{@link HealthInfoAccessPolicy}を使い、ジムの設定とDAOだけを差し替える。
 */
@ExtendWith(MockitoExtension.class)
class InjuryRecordServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 24);
  private static final LocalDateTime NOW = TODAY.atTime(10, 0);

  private static final long GYM_10 = 10L;
  private static final long STORE_11 = 11L;
  private static final long STORE_12 = 12L;

  private static final User TRAINER = staff(100, "ROLE_TRAINER", STORE_11);
  private static final User OTHER_TRAINER = staff(105, "ROLE_TRAINER", STORE_11);
  private static final User STORE_ADMIN = staff(101, "ROLE_STORE_ADMIN", STORE_11);
  private static final User ORG_ADMIN = staff(102, "ROLE_ORG_ADMIN", GYM_10);
  private static final User OTHER_STORE_ADMIN = staff(106, "ROLE_STORE_ADMIN", STORE_12);

  @Mock private InjuryRecordDao injuryRecordDao;
  @Mock private UserDao userDao;
  @Mock private OrganizationDao organizationDao;
  @Mock private UserStoreAccessDao userStoreAccessDao;
  @Mock private GymSettingService gymSettingService;
  @Mock private AuditLogService auditLogService;

  private InjuryRecordService service;
  private User member;
  private final List<InjuryRecord> records = new ArrayList<>();

  private static User staff(int id, String role, Long orgId) {
    return User.builder().userId(id).role(role).organizationId(orgId).userName("u" + id).build();
  }

  @BeforeEach
  void setUp() {
    OrganizationScopeResolver resolver =
        new OrganizationScopeResolver(organizationDao, userStoreAccessDao);
    service =
        new InjuryRecordService(
            injuryRecordDao,
            userDao,
            new MemberAccessPolicy(resolver),
            new HealthInfoAccessPolicy(resolver, gymSettingService, auditLogService),
            gymSettingService);
    member =
        User.builder()
            .userId(1)
            .role("ROLE_USER")
            .organizationId(STORE_11)
            .assignedTrainerId(100L)
            .build();
    lenient().when(userDao.selectById(1)).thenReturn(member);
    Organization s11 = new Organization();
    s11.setId(STORE_11);
    Organization s12 = new Organization();
    s12.setId(STORE_12);
    lenient()
        .when(organizationDao.selectByParentOrganizationId(GYM_10))
        .thenReturn(List.of(s11, s12));
    lenient()
        .when(userStoreAccessDao.selectStoreOrganizationIdsByUserId(anyLong()))
        .thenReturn(List.of());
    lenient().when(injuryRecordDao.selectActiveByMember(1L)).thenReturn(records);
    lenient().when(gymSettingService.isInjuryLogEnabled(STORE_11)).thenReturn(true);
    lenient().when(gymSettingService.isStaffHealthInfoVisible(STORE_11)).thenReturn(false);
    lenient()
        .doAnswer(
            inv -> {
              ((InjuryRecord) inv.getArgument(0)).setId(70L);
              return 1;
            })
        .when(injuryRecordDao)
        .insert(any());
  }

  private static InjuryRecord record(long id, LocalDate date, String part, LocalDate returnDate) {
    InjuryRecord r = new InjuryRecord();
    r.setId(id);
    r.setMemberUserId(1L);
    r.setInjuryDate(date);
    r.setBodyPart(part);
    r.setSituation("状況");
    r.setDoctorClearance("UNCONFIRMED");
    r.setReturnDate(returnDate);
    r.setCreatedAt(date.atTime(9, 0));
    return r;
  }

  private static InjuryForm form() {
    InjuryForm f = new InjuryForm();
    f.setInjuryDate(LocalDate.of(2026, 11, 10));
    f.setBodyPart("右肩");
    f.setSituation("ベンチプレス中に痛み");
    f.setResponse("肩の種目を中止、受診を勧めた");
    f.setDoctorClearance("GRANTED");
    f.setClearanceDate(LocalDate.of(2026, 11, 17));
    f.setReturnDate(LocalDate.of(2026, 12, 1));
    return f;
  }

  private static void assertForbidden(Runnable r) {
    assertThatThrownBy(r::run)
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  // ===================== 見られる人 =====================

  @Test
  void 使う店舗では担当トレーナーは常に見られ担当外のトレーナーと範囲外の管理者と会員は見られない() {
    assertThat(service.canAccess(TRAINER, member)).isTrue();
    assertThat(service.canAccess(OTHER_TRAINER, member)).isFalse();
    assertThat(service.canAccess(OTHER_STORE_ADMIN, member)).isFalse();
    assertThat(service.canAccess(member, member)).isFalse();
  }

  @Test
  void 使わない店舗では担当トレーナーも見られず書けない() {
    when(gymSettingService.isInjuryLogEnabled(STORE_11)).thenReturn(false);
    assertThat(service.canAccess(TRAINER, member)).isFalse();
    assertForbidden(() -> service.view(TRAINER, member, TODAY));
    assertForbidden(() -> service.create(TRAINER, 1L, form(), TODAY, NOW));
    verify(injuryRecordDao, never()).insert(any());
  }

  @Test
  void 管理者はジムの設定が見られないなら見られず書けない() {
    when(gymSettingService.isStaffHealthInfoVisible(STORE_11)).thenReturn(false);
    assertThat(service.canAccess(STORE_ADMIN, member)).isFalse();
    assertThat(service.canAccess(ORG_ADMIN, member)).isFalse();
    assertForbidden(() -> service.create(STORE_ADMIN, 1L, form(), TODAY, NOW));
    verify(injuryRecordDao, never()).insert(any());
  }

  @Test
  void 管理者はジムの設定が見られるなら見られて閲覧を監査ログに残す() {
    when(gymSettingService.isStaffHealthInfoVisible(STORE_11)).thenReturn(true);
    assertThat(service.canAccess(STORE_ADMIN, member)).isTrue();

    service.view(STORE_ADMIN, member, TODAY);

    verify(auditLogService)
        .record(
            eq(101L),
            eq(HealthInfoAccessPolicy.AUDIT_ACTION),
            eq("injury_records"),
            eq(1L),
            anyString(),
            anyString());
  }

  @Test
  void 監査ログを書く表示は読み取り専用のトランザクションにしない() throws Exception {
    for (String name : List.of("view", "formFor")) {
      java.lang.reflect.Method m =
          java.util.Arrays.stream(InjuryRecordService.class.getMethods())
              .filter(x -> x.getName().equals(name))
              .findFirst()
              .orElseThrow();
      org.springframework.transaction.annotation.Transactional tx =
          m.getAnnotation(org.springframework.transaction.annotation.Transactional.class);
      assertThat(tx).as(name).isNotNull();
      assertThat(tx.readOnly()).as(name).isFalse();
    }
  }

  @Test
  void 担当トレーナーの閲覧は監査ログに残さない() {
    service.view(TRAINER, member, TODAY);
    verify(auditLogService, never())
        .record(any(), anyString(), anyString(), any(), anyString(), anyString());
  }

  @Test
  void 担当を切り替えると前の担当は見られなくなる() {
    User reassigned = member.toBuilder().assignedTrainerId(105L).build();
    assertThat(service.canAccess(OTHER_TRAINER, reassigned)).isTrue();
    assertThat(service.canAccess(TRAINER, reassigned)).isFalse();
  }

  // ===================== 表示 =====================

  @Test
  void 復帰日が空か今日より後なら対応中で過ぎていれば復帰済み() {
    InjuryRecord future = record(1, LocalDate.of(2026, 11, 10), "右肩", LocalDate.of(2026, 12, 1));
    future.setDoctorClearance("GRANTED");
    future.setClearanceDate(LocalDate.of(2026, 11, 17));
    future.setResponse("肩の種目を中止、受診を勧めた");
    InjuryRecord empty = record(2, LocalDate.of(2026, 11, 1), "左膝", null);
    InjuryRecord today = record(3, LocalDate.of(2026, 10, 1), "首", TODAY);
    InjuryRecord past = record(4, LocalDate.of(2026, 8, 2), "腰", LocalDate.of(2026, 8, 9));
    past.setDoctorClearance("NOT_GRANTED");
    records.addAll(List.of(future, empty, today, past));

    InjuryView view = service.view(TRAINER, member, TODAY);

    assertThat(view.rows())
        .extracting(InjuryRow::statusLabel)
        .containsExactly("対応中", "対応中", "復帰済み", "復帰済み");
    InjuryRow first = view.rows().get(0);
    assertThat(first.dateLabel()).isEqualTo("11/10");
    assertThat(first.clearanceLabel()).isEqualTo("あり（11/17）");
    assertThat(first.returnLabel()).isEqualTo("12/1（予定）");
    assertThat(view.rows().get(1).returnLabel()).isEqualTo("—");
    assertThat(view.rows().get(1).clearanceLabel()).isEqualTo("未確認");
    assertThat(view.rows().get(3).returnLabel()).isEqualTo("8/9");
    assertThat(view.rows().get(3).clearanceLabel()).isEqualTo("なし");
  }

  // ===================== 更新と履歴 =====================

  @Test
  void 記録すると内容を保存し記録の履歴を残す() {
    Long id = service.create(TRAINER, 1L, form(), TODAY, NOW);

    assertThat(id).isEqualTo(70L);
    ArgumentCaptor<InjuryRecord> captor = ArgumentCaptor.forClass(InjuryRecord.class);
    verify(injuryRecordDao).insert(captor.capture());
    InjuryRecord r = captor.getValue();
    assertThat(r.getBodyPart()).isEqualTo("右肩");
    assertThat(r.getDoctorClearance()).isEqualTo("GRANTED");
    assertThat(r.getClearanceDate()).isEqualTo(LocalDate.of(2026, 11, 17));
    assertThat(r.getCreatedBy()).isEqualTo(100L);
    ArgumentCaptor<InjuryRecordRevision> rev = ArgumentCaptor.forClass(InjuryRecordRevision.class);
    verify(injuryRecordDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getInjuryRecordId()).isEqualTo(70L);
    assertThat(rev.getValue().getAction()).isEqualTo("CREATE");
    assertThat(rev.getValue().getReturnDate()).isEqualTo(LocalDate.of(2026, 12, 1));
  }

  @Test
  void 医師の許可があり以外なら許可日は保存しない() {
    InjuryForm f = form();
    f.setDoctorClearance("NOT_GRANTED");
    service.create(TRAINER, 1L, f, TODAY, NOW);
    ArgumentCaptor<InjuryRecord> captor = ArgumentCaptor.forClass(InjuryRecord.class);
    verify(injuryRecordDao).insert(captor.capture());
    assertThat(captor.getValue().getClearanceDate()).isNull();
  }

  @Test
  void 修正すると内容を更新し修正の履歴を残す_担当が替わっても新しい担当が修正できる() {
    InjuryRecord r = record(5, LocalDate.of(2026, 11, 10), "右肩", null);
    when(injuryRecordDao.selectActiveById(5L)).thenReturn(Optional.of(r));
    User reassigned = member.toBuilder().assignedTrainerId(105L).build();
    when(userDao.selectById(1)).thenReturn(reassigned);

    service.update(OTHER_TRAINER, 1L, 5L, form(), TODAY, NOW);

    assertThat(r.getReturnDate()).isEqualTo(LocalDate.of(2026, 12, 1));
    assertThat(r.getUpdatedBy()).isEqualTo(105L);
    assertThat(r.getUpdatedAt()).isEqualTo(NOW);
    verify(injuryRecordDao).update(r);
    ArgumentCaptor<InjuryRecordRevision> rev = ArgumentCaptor.forClass(InjuryRecordRevision.class);
    verify(injuryRecordDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getAction()).isEqualTo("UPDATE");
  }

  @Test
  void 削除は論理削除で削除前の内容を履歴に残す() {
    InjuryRecord r = record(5, LocalDate.of(2026, 11, 10), "右肩", null);
    when(injuryRecordDao.selectActiveById(5L)).thenReturn(Optional.of(r));

    service.delete(TRAINER, 1L, 5L, NOW);

    assertThat(r.getDeletedAt()).isEqualTo(NOW);
    assertThat(r.getDeletedBy()).isEqualTo(100L);
    verify(injuryRecordDao).update(r);
    ArgumentCaptor<InjuryRecordRevision> rev = ArgumentCaptor.forClass(InjuryRecordRevision.class);
    verify(injuryRecordDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getAction()).isEqualTo("DELETE");
    assertThat(rev.getValue().getBodyPart()).isEqualTo("右肩");
  }

  @Test
  void 別の会員の記録IDは見つからない扱い() {
    InjuryRecord r = record(5, LocalDate.of(2026, 11, 10), "右肩", null);
    r.setMemberUserId(2L);
    when(injuryRecordDao.selectActiveById(5L)).thenReturn(Optional.of(r));
    assertThatThrownBy(() -> service.delete(TRAINER, 1L, 5L, NOW))
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
    verify(injuryRecordDao, never()).update(any());
  }

  @Test
  void 履歴はその時点の内容を新しい順に出す() {
    InjuryRecord r = record(5, LocalDate.of(2026, 11, 10), "右肩", null);
    when(injuryRecordDao.selectActiveById(5L)).thenReturn(Optional.of(r));
    InjuryRecord changed = record(5, LocalDate.of(2026, 11, 10), "右肩", LocalDate.of(2026, 12, 1));
    InjuryRecordRevision upd = InjuryRecordRevision.of(changed, RevisionAction.UPDATE, 105L, NOW);
    upd.setActedByName("佐々木");
    InjuryRecordRevision cre =
        InjuryRecordRevision.of(r, RevisionAction.CREATE, 100L, NOW.minusDays(14));
    cre.setActedByName("山本");
    when(injuryRecordDao.selectRevisionsByRecord(5L)).thenReturn(List.of(upd, cre));

    List<InjuryRecordService.RevisionView> revs = service.revisions(TRAINER, 1L, 5L, TODAY);

    assertThat(revs)
        .extracting(InjuryRecordService.RevisionView::label)
        .containsExactly("11/24 佐々木 修正", "11/10 山本 記録");
    assertThat(revs.get(0).summary()).isEqualTo("11/10・右肩・状況・医師の許可: 未確認・復帰日: 12/1（予定）");
  }

  @Test
  void 入力の誤りは保存しない() {
    InjuryForm noDate = form();
    noDate.setInjuryDate(null);
    InjuryForm future = form();
    future.setInjuryDate(TODAY.plusDays(1));
    InjuryForm noPart = form();
    noPart.setBodyPart(" ");
    InjuryForm longPart = form();
    longPart.setBodyPart("あ".repeat(51));
    InjuryForm noSituation = form();
    noSituation.setSituation(null);
    InjuryForm longResponse = form();
    longResponse.setResponse("あ".repeat(201));
    InjuryForm badClearance = form();
    badClearance.setDoctorClearance("SEVERE");
    InjuryForm returnBefore = form();
    returnBefore.setReturnDate(LocalDate.of(2026, 11, 9));

    Map<InjuryForm, String> cases =
        Map.of(
            noDate, "日付を入力してください",
            future, "日付は今日以前を選んでください",
            noPart, "部位を入力してください",
            longPart, "部位は50文字までで入力してください",
            noSituation, "状況を入力してください",
            longResponse, "対応は200文字までで入力してください",
            badClearance, "医師の許可を選んでください",
            returnBefore, "復帰日は日付以降を選んでください");
    cases.forEach(
        (f, message) ->
            assertThatThrownBy(() -> service.create(TRAINER, 1L, f, TODAY, NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message));
    verify(injuryRecordDao, never()).insert(any());
  }

  // ===================== #12 =====================

  @Test
  void 担当会員の一覧には使う店舗の会員の対応中の記録だけを渡す() {
    User inEnabled = member;
    User inDisabled = User.builder().userId(2).role("ROLE_USER").organizationId(STORE_12).build();
    when(gymSettingService.injuryLogEnabledOrganizationIds(any())).thenReturn(Set.of(STORE_11));
    InjuryRecord ongoing = record(1, LocalDate.of(2026, 11, 10), "右肩", null);
    when(injuryRecordDao.selectOngoingByMemberIds(List.of(1L), TODAY)).thenReturn(List.of(ongoing));

    Map<Long, List<InjuryRecord>> result =
        service.ongoingForFollow(List.of(inEnabled, inDisabled), TODAY);

    assertThat(result).containsOnlyKeys(1L);
    verify(injuryRecordDao).selectOngoingByMemberIds(List.of(1L), TODAY);
  }

  @Test
  void どの店舗も使っていなければ記録を読まない() {
    when(gymSettingService.injuryLogEnabledOrganizationIds(any())).thenReturn(Set.of());
    assertThat(service.ongoingForFollow(List.of(member), TODAY)).isEmpty();
    verify(injuryRecordDao, never()).selectOngoingByMemberIds(any(), any());
  }
}
