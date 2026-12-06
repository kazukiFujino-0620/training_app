package com.example.traning.coaching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.traning.coaching.CoachingNoteService.MemoView;
import com.example.traning.coaching.CoachingNoteService.NotesView;
import com.example.traning.dao.UserDao;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 機能見直し-1-#17: 指導メモ（見られる人、担当の切り替え、引き継ぎの注意点は1つ、編集・削除は本人だけで履歴を残す）。
 *
 * <p>見られる人の判定は実物の {@link MemberAccessPolicy}・{@link OrganizationScopeResolver}を使い、DAOだけを差し替える。
 */
@ExtendWith(MockitoExtension.class)
class CoachingNoteServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 24);
  private static final LocalDateTime NOW = TODAY.atTime(10, 0);

  private static final long GYM_10 = 10L;
  private static final long STORE_11 = 11L;
  private static final long STORE_12 = 12L;

  private static final User TRAINER = staff(100, "ROLE_TRAINER", STORE_11, "山本 健");
  private static final User NEW_TRAINER = staff(105, "ROLE_TRAINER", STORE_11, "佐々木 舞");
  private static final User STORE_ADMIN = staff(101, "ROLE_STORE_ADMIN", STORE_11, "店舗 管理");
  private static final User OTHER_STORE_ADMIN = staff(106, "ROLE_STORE_ADMIN", STORE_12, "別店舗");
  private static final User ORG_ADMIN = staff(102, "ROLE_ORG_ADMIN", GYM_10, "ジム 管理");
  private static final User OTHER_ORG_ADMIN = staff(107, "ROLE_ORG_ADMIN", 20L, "別ジム");
  private static final User ADMIN = staff(103, "ROLE_ADMIN", null, "システム 管理");

  @Mock private CoachingNoteDao coachingNoteDao;
  @Mock private UserDao userDao;
  @Mock private OrganizationDao organizationDao;
  @Mock private UserStoreAccessDao userStoreAccessDao;

  private CoachingNoteService service;
  private User member;
  private final List<CoachingNote> notes = new ArrayList<>();
  private final List<CoachingNoteRevision> revisions = new ArrayList<>();

  private static User staff(int id, String role, Long orgId, String name) {
    return User.builder().userId(id).role(role).organizationId(orgId).userName(name).build();
  }

  @BeforeEach
  void setUp() {
    OrganizationScopeResolver resolver =
        new OrganizationScopeResolver(organizationDao, userStoreAccessDao);
    service = new CoachingNoteService(coachingNoteDao, userDao, new MemberAccessPolicy(resolver));
    member =
        User.builder()
            .userId(1)
            .userName("佐藤 花子")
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
    lenient().when(coachingNoteDao.selectActiveByMember(1L)).thenReturn(notes);
    lenient().when(coachingNoteDao.selectRevisionsByMember(1L)).thenReturn(revisions);
    // insert で ID を振る
    lenient()
        .doAnswer(
            inv -> {
              ((CoachingNote) inv.getArgument(0)).setId(50L);
              return 1;
            })
        .when(coachingNoteDao)
        .insert(any());
  }

  private static CoachingNote note(
      long id, String type, String body, long createdBy, String createdByName, LocalDateTime at) {
    CoachingNote n = new CoachingNote();
    n.setId(id);
    n.setMemberUserId(1L);
    n.setNoteType(type);
    n.setBody(body);
    n.setCreatedBy(createdBy);
    n.setCreatedByName(createdByName);
    n.setCreatedAt(at);
    return n;
  }

  private static CoachingNoteRevision rev(
      long noteId, RevisionAction action, String body, String name, LocalDateTime at) {
    CoachingNoteRevision r = new CoachingNoteRevision();
    r.setNoteId(noteId);
    r.setAction(action.name());
    r.setBody(body);
    r.setActedByName(name);
    r.setActedAt(at);
    return r;
  }

  private static void assertForbidden(Runnable r) {
    assertThatThrownBy(r::run)
        .isInstanceOf(ResponseStatusException.class)
        .extracting(e -> ((ResponseStatusException) e).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  // ===================== 見られる人 =====================

  @Test
  void 今の担当トレーナーと範囲内の管理者は見られ担当外のトレーナーと範囲外の管理者と会員は見られない() {
    assertThat(service.canAccess(TRAINER, member)).isTrue();
    assertThat(service.canAccess(STORE_ADMIN, member)).isTrue();
    assertThat(service.canAccess(ORG_ADMIN, member)).isTrue();
    assertThat(service.canAccess(ADMIN, member)).isTrue();

    assertThat(service.canAccess(NEW_TRAINER, member)).isFalse();
    assertThat(service.canAccess(OTHER_STORE_ADMIN, member)).isFalse();
    assertThat(service.canAccess(OTHER_ORG_ADMIN, member)).isFalse();
    assertThat(service.canAccess(member, member)).isFalse();
  }

  @Test
  void 担当を切り替えると新しい担当は過去のメモをすべて見られ前の担当は見られなくなる() {
    notes.add(note(1, CoachingNote.MEMO, "前の担当のメモ", 100, "山本 健", NOW.minusDays(10)));
    User reassigned = member.toBuilder().assignedTrainerId(105L).build();
    when(userDao.selectById(1)).thenReturn(reassigned);

    NotesView view = service.view(NEW_TRAINER, reassigned, TODAY);
    assertThat(view.memos()).extracting(MemoView::body).containsExactly("前の担当のメモ");
    // 前の担当のメモは新しい担当には編集できない（書いた本人だけ）
    assertThat(view.memos().get(0).canEdit()).isFalse();

    assertThat(service.canAccess(TRAINER, reassigned)).isFalse();
    assertForbidden(() -> service.view(TRAINER, reassigned, TODAY));
    assertForbidden(() -> service.createMemo(TRAINER, 1L, "書けない", NOW));
  }

  @Test
  void 担当外のトレーナーは書けず保存しない() {
    assertForbidden(() -> service.createMemo(NEW_TRAINER, 1L, "メモ", NOW));
    assertForbidden(() -> service.saveHandover(NEW_TRAINER, 1L, "注意点", NOW));
    assertForbidden(() -> service.updateMemo(NEW_TRAINER, 1L, 1L, "メモ", NOW));
    assertForbidden(() -> service.deleteMemo(NEW_TRAINER, 1L, 1L, NOW));
    verify(coachingNoteDao, never()).insert(any());
    verify(coachingNoteDao, never()).update(any());
  }

  @Test
  void 退会した会員は見られない() {
    User deleted = member.toBuilder().deletedAt(NOW).build();
    assertThat(service.canAccess(TRAINER, deleted)).isFalse();
  }

  // ===================== 表示 =====================

  @Test
  void 引き継ぎの注意点は上に固定し普段のメモは新しい順で編集済みと履歴を出す() {
    CoachingNote handover =
        note(9, CoachingNote.HANDOVER, "右肩に違和感が出やすい", 100, "山本", NOW.minusDays(10));
    handover.setUpdatedAt(LocalDateTime.of(2026, 11, 20, 9, 0));
    handover.setUpdatedBy(100L);
    handover.setUpdatedByName("山本");
    CoachingNote memo1 =
        note(
            2, CoachingNote.MEMO, "スクワットのフォームを確認", 100, "山本", LocalDateTime.of(2026, 11, 24, 9, 0));
    CoachingNote memo2 =
        note(1, CoachingNote.MEMO, "目標を週3回に", 100, "山本", LocalDateTime.of(2026, 11, 18, 9, 0));
    memo2.setUpdatedAt(LocalDateTime.of(2026, 11, 19, 9, 0));
    memo2.setUpdatedBy(100L);
    memo2.setUpdatedByName("山本");
    notes.addAll(List.of(memo1, handover, memo2));
    revisions.add(
        rev(1, RevisionAction.UPDATE, "目標を週3回に", "山本", LocalDateTime.of(2026, 11, 19, 9, 0)));
    revisions.add(
        rev(1, RevisionAction.CREATE, "目標を週2回に", "山本", LocalDateTime.of(2026, 11, 18, 9, 0)));

    NotesView view = service.view(TRAINER, member, TODAY);

    assertThat(view.handover().label()).isEqualTo("引き継ぎの注意点（11/20 山本 更新）");
    assertThat(view.handover().body()).isEqualTo("右肩に違和感が出やすい");
    assertThat(view.memos())
        .extracting(MemoView::metaLabel)
        .containsExactly("11/24 山本", "11/18 山本（11/19 編集）");
    assertThat(view.memos().get(0).edited()).isFalse();
    assertThat(view.memos().get(1).edited()).isTrue();
    assertThat(view.memos().get(1).revisions())
        .extracting(CoachingNoteService.RevisionView::label)
        .containsExactly("11/19 山本 編集", "11/18 山本 作成");
    assertThat(view.memos()).allMatch(MemoView::canEdit);
  }

  @Test
  void 引き継ぎの注意点がまだ無ければ見出しだけ() {
    NotesView view = service.view(TRAINER, member, TODAY);
    assertThat(view.handover().id()).isNull();
    assertThat(view.handover().label()).isEqualTo("引き継ぎの注意点");
    assertThat(view.memos()).isEmpty();
  }

  @Test
  void 去年のメモは年を付けて表示する() {
    notes.add(note(1, CoachingNote.MEMO, "去年", 100, "山本", LocalDateTime.of(2025, 12, 28, 9, 0)));
    assertThat(service.view(TRAINER, member, TODAY).memos().get(0).metaLabel())
        .isEqualTo("2025/12/28 山本");
  }

  @Test
  void 他の人のメモは編集も削除もできない() {
    notes.add(note(1, CoachingNote.MEMO, "店舗管理者のメモ", 101, "店舗 管理", NOW));
    assertThat(service.view(TRAINER, member, TODAY).memos().get(0).canEdit()).isFalse();

    when(coachingNoteDao.selectActiveById(1L)).thenReturn(Optional.of(notes.get(0)));
    assertForbidden(() -> service.updateMemo(TRAINER, 1L, 1L, "書き換え", NOW));
    assertForbidden(() -> service.deleteMemo(TRAINER, 1L, 1L, NOW));
    verify(coachingNoteDao, never()).update(any());
  }

  @Test
  void 別の会員のメモIDを指定しても変更できない() {
    CoachingNote others = note(1, CoachingNote.MEMO, "別の会員", 100, "山本", NOW);
    others.setMemberUserId(2L);
    when(coachingNoteDao.selectActiveById(1L)).thenReturn(Optional.of(others));
    assertForbidden(() -> service.updateMemo(TRAINER, 1L, 1L, "書き換え", NOW));
  }

  // ===================== 更新と履歴 =====================

  @Test
  void メモを書くと作成の履歴を残す() {
    Long id = service.createMemo(TRAINER, 1L, "  スクワットのフォームを確認  ", NOW);

    assertThat(id).isEqualTo(50L);
    ArgumentCaptor<CoachingNote> captor = ArgumentCaptor.forClass(CoachingNote.class);
    verify(coachingNoteDao).insert(captor.capture());
    assertThat(captor.getValue().getNoteType()).isEqualTo(CoachingNote.MEMO);
    assertThat(captor.getValue().getBody()).isEqualTo("スクワットのフォームを確認");
    assertThat(captor.getValue().getCreatedBy()).isEqualTo(100L);
    ArgumentCaptor<CoachingNoteRevision> rev = ArgumentCaptor.forClass(CoachingNoteRevision.class);
    verify(coachingNoteDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getNoteId()).isEqualTo(50L);
    assertThat(rev.getValue().getAction()).isEqualTo("CREATE");
    assertThat(rev.getValue().getBody()).isEqualTo("スクワットのフォームを確認");
  }

  @Test
  void 本人がメモを編集すると内容を更新し編集の履歴を残す() {
    CoachingNote memo = note(1, CoachingNote.MEMO, "目標を週2回に", 100, "山本", NOW.minusDays(1));
    when(coachingNoteDao.selectActiveById(1L)).thenReturn(Optional.of(memo));

    service.updateMemo(TRAINER, 1L, 1L, "目標を週3回に", NOW);

    assertThat(memo.getBody()).isEqualTo("目標を週3回に");
    assertThat(memo.getUpdatedAt()).isEqualTo(NOW);
    assertThat(memo.getUpdatedBy()).isEqualTo(100L);
    verify(coachingNoteDao).update(memo);
    ArgumentCaptor<CoachingNoteRevision> rev = ArgumentCaptor.forClass(CoachingNoteRevision.class);
    verify(coachingNoteDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getAction()).isEqualTo("UPDATE");
    assertThat(rev.getValue().getBody()).isEqualTo("目標を週3回に");
  }

  @Test
  void 本人がメモを削除すると論理削除で削除前の内容を履歴に残す() {
    CoachingNote memo = note(1, CoachingNote.MEMO, "消すメモ", 100, "山本", NOW.minusDays(1));
    when(coachingNoteDao.selectActiveById(1L)).thenReturn(Optional.of(memo));

    service.deleteMemo(TRAINER, 1L, 1L, NOW);

    assertThat(memo.getDeletedAt()).isEqualTo(NOW);
    assertThat(memo.getDeletedBy()).isEqualTo(100L);
    assertThat(memo.getBody()).isEqualTo("消すメモ");
    verify(coachingNoteDao).update(memo);
    ArgumentCaptor<CoachingNoteRevision> rev = ArgumentCaptor.forClass(CoachingNoteRevision.class);
    verify(coachingNoteDao).insertRevision(rev.capture());
    assertThat(rev.getValue().getAction()).isEqualTo("DELETE");
    assertThat(rev.getValue().getBody()).isEqualTo("消すメモ");
  }

  @Test
  void 引き継ぎの注意点は会員ごとに1つで2回目からは誰が書いても同じものを更新する() {
    when(coachingNoteDao.selectActiveHandoverForUpdate(1L)).thenReturn(Optional.empty());
    service.saveHandover(TRAINER, 1L, "右肩に違和感", NOW);
    ArgumentCaptor<CoachingNote> captor = ArgumentCaptor.forClass(CoachingNote.class);
    verify(coachingNoteDao).insert(captor.capture());
    assertThat(captor.getValue().getNoteType()).isEqualTo(CoachingNote.HANDOVER);

    CoachingNote existing = captor.getValue();
    when(coachingNoteDao.selectActiveHandoverForUpdate(1L)).thenReturn(Optional.of(existing));
    service.saveHandover(STORE_ADMIN, 1L, "右肩に違和感。平日夜は来館が少ない", NOW.plusDays(1));

    verify(coachingNoteDao).update(existing);
    assertThat(existing.getBody()).isEqualTo("右肩に違和感。平日夜は来館が少ない");
    assertThat(existing.getUpdatedBy()).isEqualTo(101L);
    ArgumentCaptor<CoachingNoteRevision> rev = ArgumentCaptor.forClass(CoachingNoteRevision.class);
    verify(coachingNoteDao, org.mockito.Mockito.times(2)).insertRevision(rev.capture());
    assertThat(rev.getAllValues())
        .extracting(CoachingNoteRevision::getAction)
        .containsExactly("CREATE", "UPDATE");
  }

  @Test
  void 内容が変わらなければ履歴を増やさない() {
    CoachingNote memo = note(1, CoachingNote.MEMO, "同じ", 100, "山本", NOW.minusDays(1));
    when(coachingNoteDao.selectActiveById(1L)).thenReturn(Optional.of(memo));
    service.updateMemo(TRAINER, 1L, 1L, "同じ", NOW);
    verify(coachingNoteDao, never()).update(any());
    verify(coachingNoteDao, never()).insertRevision(any());
  }

  @Test
  void 空と1000文字を超える内容は保存しない() {
    assertThatThrownBy(() -> service.createMemo(TRAINER, 1L, "   ", NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("内容を入力してください");
    assertThatThrownBy(() -> service.createMemo(TRAINER, 1L, "あ".repeat(1001), NOW))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("内容は1000文字までで入力してください");
    service.createMemo(TRAINER, 1L, "あ".repeat(1000), NOW);
    verify(coachingNoteDao).insert(any());
  }
}
