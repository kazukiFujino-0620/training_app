package com.example.traning.coaching;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.seasar.doma.Dao;
import org.seasar.doma.Insert;
import org.seasar.doma.Select;
import org.seasar.doma.Update;
import org.seasar.doma.boot.ConfigAutowireable;

/** けがの記録（injury_records）と変更の履歴（injury_record_revisions）のDAO（機能見直し-1-#17）。 */
@Dao
@ConfigAutowireable
public interface InjuryRecordDao {

  /** 会員の削除されていない記録（日付の新しい順）。 */
  @Select
  List<InjuryRecord> selectActiveByMember(Long memberUserId);

  @Select
  Optional<InjuryRecord> selectActiveById(Long id);

  /** 対応中（復帰日が空、または今日より後）の記録（担当会員の一覧の印）。 */
  @Select
  List<InjuryRecord> selectOngoingByMemberIds(List<Long> memberIds, LocalDate today);

  @Insert
  int insert(InjuryRecord record);

  @Update
  int update(InjuryRecord record);

  @Insert(exclude = {"actedByName"})
  int insertRevision(InjuryRecordRevision revision);

  /** 記録の変更の履歴（操作した人の名前付き、新しい順）。 */
  @Select
  List<InjuryRecordRevision> selectRevisionsByRecord(Long injuryRecordId);
}
