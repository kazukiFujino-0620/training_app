package com.example.traning.coaching;

import com.example.traning.dao.UserDao;
import com.example.traning.organization.MemberAccessPolicy;
import com.example.traning.user.User;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * 指導メモ（機能見直し-1-#17、Q17-2 A: 普段のメモ＋会員ごとに1つの「引き継ぎの注意点」を一番上に固定）。
 *
 * <ul>
 *   <li>見る・書けるのは今の担当トレーナーと、担当範囲の店舗・ジム・システム管理者（{@link
 *       MemberAccessPolicy#isResponsibleStaff}）。担当外のトレーナー・会員は不可
 *   <li>担当が替わると、新しい担当が過去のメモをすべて見られ、前の担当は見られなくなる（Q17-1 A。今の担当かだけで判定する）
 *   <li>普段のメモの編集・削除は書いた本人だけ。引き継ぎの注意点は書ける人なら誰でも編集できる
 *   <li>編集・削除は履歴を残す（削除は論理削除、内容は {@code coaching_note_revisions} に残る）
 * </ul>
 */
@Service
public class CoachingNoteService {

  /** メモ・引き継ぎの注意点の上限（文字数）。 */
  public static final int BODY_MAX_LENGTH = 1000;

  private final CoachingNoteDao coachingNoteDao;
  private final UserDao userDao;
  private final MemberAccessPolicy memberAccessPolicy;

  public CoachingNoteService(
      CoachingNoteDao coachingNoteDao, UserDao userDao, MemberAccessPolicy memberAccessPolicy) {
    this.coachingNoteDao = coachingNoteDao;
    this.userDao = userDao;
    this.memberAccessPolicy = memberAccessPolicy;
  }

  // ===================== 表示データ =====================

  /** 変更の履歴の1行。例: label「11/19 山本 編集」。 */
  public record RevisionView(String label, String body) {}

  /**
   * 引き継ぎの注意点。まだ無ければ id・body が null。
   *
   * @param label 例: 「引き継ぎの注意点（11/20 山本 更新）」。まだ無ければ「引き継ぎの注意点」
   */
  public record HandoverView(
      Long id, String label, String body, boolean edited, List<RevisionView> revisions) {}

  /**
   * 普段のメモ。
   *
   * @param metaLabel 例: 「11/24 山本」「11/18 山本（11/19 編集）」
   * @param canEdit 編集・削除できるか（書いた本人だけ）
   */
  public record MemoView(
      Long id,
      String metaLabel,
      String body,
      boolean canEdit,
      boolean edited,
      List<RevisionView> revisions) {}

  /** 会員詳細の「指導メモ」カード。 */
  public record NotesView(HandoverView handover, List<MemoView> memos) {

    public int maxLength() {
      return BODY_MAX_LENGTH;
    }
  }

  /** 会員詳細に指導メモのカードを出してよいか。 */
  public boolean canAccess(User viewer, User member) {
    return member != null
        && member.getDeletedAt() == null
        && memberAccessPolicy.isResponsibleStaff(viewer, member);
  }

  /**
   * 会員詳細の「指導メモ」カード。
   *
   * @throws ResponseStatusException 見られない会員は403
   */
  @Transactional(readOnly = true)
  public NotesView view(User viewer, User member, LocalDate today) {
    requireAccess(viewer, member);
    long memberId = member.getUserId().longValue();
    Map<Long, List<CoachingNoteRevision>> revisions = new HashMap<>();
    for (CoachingNoteRevision r : coachingNoteDao.selectRevisionsByMember(memberId)) {
      revisions.computeIfAbsent(r.getNoteId(), k -> new ArrayList<>()).add(r);
    }
    HandoverView handover = new HandoverView(null, "引き継ぎの注意点", null, false, List.of());
    List<MemoView> memos = new ArrayList<>();
    for (CoachingNote n : coachingNoteDao.selectActiveByMember(memberId)) {
      List<RevisionView> revs = revisionViews(revisions.get(n.getId()), today);
      boolean edited = n.getUpdatedAt() != null;
      if (CoachingNote.HANDOVER.equals(n.getNoteType())) {
        if (handover.id() != null) continue; // 念のため最初の1件だけ
        LocalDateTime at = edited ? n.getUpdatedAt() : n.getCreatedAt();
        String name = edited ? n.getUpdatedByName() : n.getCreatedByName();
        String label =
            "引き継ぎの注意点（"
                + CoachingDates.label(at.toLocalDate(), today)
                + " "
                + CoachingDates.name(name)
                + " 更新）";
        handover = new HandoverView(n.getId(), label, n.getBody(), edited, revs);
      } else {
        StringBuilder meta = new StringBuilder();
        meta.append(CoachingDates.label(n.getCreatedAt().toLocalDate(), today))
            .append(" ")
            .append(CoachingDates.name(n.getCreatedByName()));
        if (edited) {
          meta.append("（");
          meta.append(CoachingDates.label(n.getUpdatedAt().toLocalDate(), today));
          if (!Objects.equals(n.getUpdatedBy(), n.getCreatedBy())) {
            meta.append(" ").append(CoachingDates.name(n.getUpdatedByName()));
          }
          meta.append(" 編集）");
        }
        memos.add(
            new MemoView(
                n.getId(), meta.toString(), n.getBody(), isAuthor(viewer, n), edited, revs));
      }
    }
    return new NotesView(handover, memos);
  }

  private static List<RevisionView> revisionViews(
      List<CoachingNoteRevision> revs, LocalDate today) {
    if (revs == null) return List.of();
    return revs.stream()
        .map(
            r ->
                new RevisionView(
                    CoachingDates.label(r.getActedAt().toLocalDate(), today)
                        + " "
                        + CoachingDates.name(r.getActedByName())
                        + " "
                        + RevisionAction.parse(r.getAction()).noteLabel(),
                    r.getBody()))
        .toList();
  }

  // ===================== 更新 =====================

  /** 普段のメモを書く。 */
  @Transactional
  public Long createMemo(User viewer, Long memberId, String body, LocalDateTime now) {
    loadAccessibleMember(viewer, memberId);
    String text = validateBody(body);
    CoachingNote note = new CoachingNote();
    note.setMemberUserId(memberId);
    note.setNoteType(CoachingNote.MEMO);
    note.setBody(text);
    note.setCreatedBy(viewer.getUserId().longValue());
    note.setCreatedAt(now);
    coachingNoteDao.insert(note);
    coachingNoteDao.insertRevision(revision(note, RevisionAction.CREATE, viewer, now));
    return note.getId();
  }

  /**
   * 普段のメモを編集する（書いた本人だけ）。
   *
   * @throws ResponseStatusException 見られない会員・他の人のメモ・存在しないメモは403
   */
  @Transactional
  public void updateMemo(User viewer, Long memberId, Long noteId, String body, LocalDateTime now) {
    loadAccessibleMember(viewer, memberId);
    CoachingNote note = loadOwnMemo(viewer, memberId, noteId);
    String text = validateBody(body);
    if (text.equals(note.getBody())) return;
    note.setBody(text);
    note.setUpdatedBy(viewer.getUserId().longValue());
    note.setUpdatedAt(now);
    coachingNoteDao.update(note);
    coachingNoteDao.insertRevision(revision(note, RevisionAction.UPDATE, viewer, now));
  }

  /** 普段のメモを削除する（書いた本人だけ。論理削除で、内容は履歴に残る）。 */
  @Transactional
  public void deleteMemo(User viewer, Long memberId, Long noteId, LocalDateTime now) {
    loadAccessibleMember(viewer, memberId);
    CoachingNote note = loadOwnMemo(viewer, memberId, noteId);
    note.setDeletedBy(viewer.getUserId().longValue());
    note.setDeletedAt(now);
    coachingNoteDao.update(note);
    coachingNoteDao.insertRevision(revision(note, RevisionAction.DELETE, viewer, now));
  }

  /** 引き継ぎの注意点を書く・編集する（会員ごとに1つ。書ける人なら誰でも）。 */
  @Transactional
  public void saveHandover(User viewer, Long memberId, String body, LocalDateTime now) {
    loadAccessibleMember(viewer, memberId);
    String text = validateBody(body);
    Optional<CoachingNote> existing = coachingNoteDao.selectActiveHandoverForUpdate(memberId);
    if (existing.isPresent()) {
      CoachingNote note = existing.get();
      if (text.equals(note.getBody())) return;
      note.setBody(text);
      note.setUpdatedBy(viewer.getUserId().longValue());
      note.setUpdatedAt(now);
      coachingNoteDao.update(note);
      coachingNoteDao.insertRevision(revision(note, RevisionAction.UPDATE, viewer, now));
      return;
    }
    CoachingNote note = new CoachingNote();
    note.setMemberUserId(memberId);
    note.setNoteType(CoachingNote.HANDOVER);
    note.setBody(text);
    note.setCreatedBy(viewer.getUserId().longValue());
    note.setCreatedAt(now);
    coachingNoteDao.insert(note);
    coachingNoteDao.insertRevision(revision(note, RevisionAction.CREATE, viewer, now));
  }

  // ===================== 内部 =====================

  private void requireAccess(User viewer, User member) {
    if (!canAccess(viewer, member)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "この会員の指導メモを見る権限がありません");
    }
  }

  private User loadAccessibleMember(User viewer, Long memberId) {
    User member = memberId == null ? null : userDao.selectById(memberId.intValue());
    requireAccess(viewer, member);
    return member;
  }

  private CoachingNote loadOwnMemo(User viewer, Long memberId, Long noteId) {
    CoachingNote note =
        coachingNoteDao
            .selectActiveById(noteId)
            .filter(n -> memberId.equals(n.getMemberUserId()))
            .filter(n -> CoachingNote.MEMO.equals(n.getNoteType()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "このメモは変更できません"));
    if (!isAuthor(viewer, note)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "メモを変更できるのは書いた本人だけです");
    }
    return note;
  }

  private static boolean isAuthor(User viewer, CoachingNote note) {
    return viewer.getUserId() != null
        && note.getCreatedBy() != null
        && note.getCreatedBy() == viewer.getUserId().longValue();
  }

  static String validateBody(String body) {
    String text = body == null ? "" : body.strip();
    if (text.isEmpty()) {
      throw new IllegalArgumentException("内容を入力してください");
    }
    if (text.codePointCount(0, text.length()) > BODY_MAX_LENGTH) {
      throw new IllegalArgumentException("内容は" + BODY_MAX_LENGTH + "文字までで入力してください");
    }
    return text;
  }

  private static CoachingNoteRevision revision(
      CoachingNote note, RevisionAction action, User viewer, LocalDateTime now) {
    CoachingNoteRevision r = new CoachingNoteRevision();
    r.setNoteId(note.getId());
    r.setAction(action.name());
    r.setBody(note.getBody());
    r.setActedBy(viewer.getUserId().longValue());
    r.setActedAt(now);
    return r;
  }
}
