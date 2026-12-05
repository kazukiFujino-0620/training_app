package com.example.traning.coaching;

import java.util.List;
import java.util.Optional;
import org.seasar.doma.Dao;
import org.seasar.doma.Insert;
import org.seasar.doma.Select;
import org.seasar.doma.Update;
import org.seasar.doma.boot.ConfigAutowireable;

/** 指導メモ（coaching_notes）と変更の履歴（coaching_note_revisions）のDAO（機能見直し-1-#17）。 */
@Dao
@ConfigAutowireable
public interface CoachingNoteDao {

  /** 会員の削除されていないメモ（書いた人・編集した人の名前付き、新しい順）。引き継ぎの注意点も含む。 */
  @Select
  List<CoachingNote> selectActiveByMember(Long memberUserId);

  /** 削除されていないメモ1件（会員の確認はサービスで行う）。 */
  @Select
  Optional<CoachingNote> selectActiveById(Long id);

  /** 会員の引き継ぎの注意点（削除されていないもの）。行ロックを取り、同時に2つ作らないようにする。 */
  @Select
  Optional<CoachingNote> selectActiveHandoverForUpdate(Long memberUserId);

  @Insert(exclude = {"createdByName", "updatedByName"})
  int insert(CoachingNote note);

  @Update(exclude = {"createdByName", "updatedByName"})
  int update(CoachingNote note);

  @Insert(exclude = {"actedByName"})
  int insertRevision(CoachingNoteRevision revision);

  /** 会員のメモの変更の履歴（操作した人の名前付き、新しい順）。 */
  @Select
  List<CoachingNoteRevision> selectRevisionsByMember(Long memberUserId);
}
