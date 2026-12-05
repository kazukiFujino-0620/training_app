package com.example.traning.organization;

import java.util.List;
import org.seasar.doma.Dao;
import org.seasar.doma.Delete;
import org.seasar.doma.Insert;
import org.seasar.doma.Select;
import org.seasar.doma.boot.ConfigAutowireable;

/** けがの記録を使う店舗（injury_log_stores）のDAO（機能見直し-1-#17）。行がある店舗だけ使う。 */
@Dao
@ConfigAutowireable
public interface InjuryLogStoreDao {

  /** 指定した店舗のうち、けがの記録を使う店舗のID。 */
  @Select
  List<Long> selectEnabledStoreIds(List<Long> storeIds);

  /** 店舗を使うにする（既にあれば何もしない）。 */
  @Insert(sqlFile = true)
  int insertIgnore(Long storeOrganizationId, Long enabledBy);

  /** 指定した店舗の「使う」を外す。 */
  @Delete(sqlFile = true)
  int deleteByStoreIds(List<Long> storeIds);
}
