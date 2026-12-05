package com.example.traning.organization;

import com.example.traning.user.Role;
import com.example.traning.user.User;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * ジムごとの設定の読み書き（機能見直し-1-#15 Q15-2）。会員・店舗の organization_id から所属ジムを解決して設定を引く。
 *
 * <p>設定を変えられるのはジム管理者（自分のジムのみ）とシステム管理者。店舗ごとの上書きはしない。
 *
 * <p>けがの記録（機能見直し-1-#17）だけは、ジムで「使う」にしたうえで店舗ごとに使う・使わないを選ぶ。 「使う」にできるのは、システム管理者がそのジムを法務の確認済みにした後だけ。
 */
@Service
public class GymSettingService {

  private final GymSettingDao gymSettingDao;
  private final OrganizationDao organizationDao;
  private final InjuryLogStoreDao injuryLogStoreDao;

  public GymSettingService(
      GymSettingDao gymSettingDao,
      OrganizationDao organizationDao,
      InjuryLogStoreDao injuryLogStoreDao) {
    this.gymSettingDao = gymSettingDao;
    this.organizationDao = organizationDao;
    this.injuryLogStoreDao = injuryLogStoreDao;
  }

  /** 組織（店舗またはジム）が属するジムの organization_id を返す。店舗なら親のジム、ジムならそれ自身。 組織が見つからない・全組織共通（ALL）の場合は空。 */
  public Optional<Long> resolveGymId(Long organizationId) {
    if (organizationId == null) {
      return Optional.empty();
    }
    return organizationDao
        .selectById(organizationId)
        .flatMap(
            org -> {
              if (OrganizationType.GYM.name().equals(org.getType())) {
                return Optional.of(org.getId());
              }
              if (OrganizationType.STORE.name().equals(org.getType())) {
                return Optional.ofNullable(org.getParentOrganizationId());
              }
              return Optional.empty();
            });
  }

  /** ジムの設定。行が無い場合は初期値（全項目が控えめな側）の設定を返す（保存はしない）。 */
  public GymSetting getForGym(Long gymId) {
    return gymSettingDao
        .selectByOrganizationId(gymId)
        .orElseGet(
            () -> {
              GymSetting defaults = new GymSetting();
              defaults.setOrganizationId(gymId);
              return defaults;
            });
  }

  /** 組織（店舗またはジム）が属するジムで、店舗管理者・ジム管理者が会員の健康に関わる情報を見られるか。不明な場合は見られない。 */
  public boolean isStaffHealthInfoVisible(Long organizationId) {
    return resolveGymId(organizationId)
        .map(gymId -> Boolean.TRUE.equals(getForGym(gymId).getStaffHealthInfoVisible()))
        .orElse(false);
  }

  /** 操作者が設定を変えられるジムの一覧。ジム管理者は自分のジムのみ、システム管理者は全ジム。 */
  public List<Organization> listEditableGyms(User actor) {
    Role role = Role.fromValue(actor.getRole());
    if (role == Role.ADMIN) {
      return organizationDao.selectAll().stream()
          .filter(o -> OrganizationType.GYM.name().equals(o.getType()))
          .toList();
    }
    if (role == Role.ORG_ADMIN) {
      return organizationDao
          .selectById(actor.getOrganizationId())
          .filter(o -> OrganizationType.GYM.name().equals(o.getType()))
          .map(List::of)
          .orElse(List.of());
    }
    return List.of();
  }

  @Transactional
  public void updateStaffHealthInfoVisible(User actor, Long gymId, boolean visible) {
    updateSettings(actor, gymId, visible, null, null);
  }

  /**
   * ジムの設定画面の保存。
   *
   * @param injuryLogEnabled けがの記録を使うか。null なら変えない（法務の確認前は画面で選べないため送られない）
   * @param injuryLogStoreIds けがの記録を使う店舗（このジムの店舗のみ）。「使う」のときだけ見る
   * @throws ResponseStatusException 変更できないジムは403
   * @throws IllegalArgumentException 法務の確認前に「使う」にした、使う店舗が無い・他のジムの店舗を含む場合（何も保存しない）
   */
  @Transactional
  public void updateSettings(
      User actor,
      Long gymId,
      boolean staffHealthInfoVisible,
      Boolean injuryLogEnabled,
      Collection<Long> injuryLogStoreIds) {
    requireEditable(actor, gymId);
    Optional<GymSetting> existing = gymSettingDao.selectByOrganizationId(gymId);
    GymSetting setting = existing.orElseGet(GymSetting::new);

    List<Long> gymStoreIds = null;
    Set<Long> selectedStoreIds = null;
    if (injuryLogEnabled != null) {
      if (injuryLogEnabled && !Boolean.TRUE.equals(setting.getInjuryLogLegalConfirmed())) {
        throw new IllegalArgumentException(INJURY_LOG_LOCKED_MESSAGE);
      }
      if (injuryLogEnabled) {
        gymStoreIds = storesOf(gymId).stream().map(Organization::getId).toList();
        selectedStoreIds = new LinkedHashSet<>();
        if (injuryLogStoreIds != null) {
          injuryLogStoreIds.stream().filter(Objects::nonNull).forEach(selectedStoreIds::add);
        }
        if (selectedStoreIds.isEmpty()) {
          throw new IllegalArgumentException("けがの記録を使う店舗を1つ以上選んでください。");
        }
        if (!new HashSet<>(gymStoreIds).containsAll(selectedStoreIds)) {
          throw new IllegalArgumentException("このジムの店舗だけを選んでください。");
        }
      }
      setting.setInjuryLogEnabled(injuryLogEnabled);
    }

    setting.setOrganizationId(gymId);
    setting.setStaffHealthInfoVisible(staffHealthInfoVisible);
    setting.setUpdatedBy(actor.getUserId().longValue());
    save(setting, existing.isPresent());

    // 「使わない」にしたときは店舗の選択を残す（データも残す）。「使う」のときは選んだ店舗に置き換える
    if (selectedStoreIds != null) {
      if (!gymStoreIds.isEmpty()) {
        injuryLogStoreDao.deleteByStoreIds(gymStoreIds);
      }
      for (Long storeId : selectedStoreIds) {
        injuryLogStoreDao.insertIgnore(storeId, actor.getUserId().longValue());
      }
    }
  }

  // ===================== けがの記録（機能見直し-1-#17） =====================

  /** 法務の確認が済んでいないジムで「使う」にしようとしたときの文言（設定画面のロックの説明と同じ）。 */
  public static final String INJURY_LOG_LOCKED_MESSAGE =
      "法務の確認が済んでいないため、まだ有効にできません。確認が済むと、システム管理者が使えるようにします。";

  /**
   * 法務の確認済みにする・外す。システム管理者だけ（監査ログはコントローラーで記録する）。外すと、けがの記録は使わない扱いになる（データは残す）。
   *
   * @throws ResponseStatusException システム管理者以外・ジムでない場合は403
   */
  @Transactional
  public void updateInjuryLogLegalConfirmed(
      User actor, Long gymId, boolean confirmed, LocalDateTime now) {
    if (Role.fromValue(actor.getRole()) != Role.ADMIN) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "法務の確認を変更できるのはシステム管理者だけです");
    }
    requireEditable(actor, gymId);
    Optional<GymSetting> existing = gymSettingDao.selectByOrganizationId(gymId);
    GymSetting setting = existing.orElseGet(GymSetting::new);
    setting.setOrganizationId(gymId);
    setting.setInjuryLogLegalConfirmed(confirmed);
    setting.setInjuryLogLegalConfirmedBy(confirmed ? actor.getUserId().longValue() : null);
    setting.setInjuryLogLegalConfirmedAt(confirmed ? now : null);
    setting.setUpdatedBy(actor.getUserId().longValue());
    save(setting, existing.isPresent());
  }

  /** ジムの店舗（設定画面の「使う店舗」の選択肢）。 */
  public List<Organization> storesOf(Long gymId) {
    return organizationDao.selectByParentOrganizationId(gymId).stream()
        .filter(o -> OrganizationType.STORE.name().equals(o.getType()))
        .toList();
  }

  /** ジムの店舗のうち、けがの記録を使う店舗として選ばれているもの（ジムで使わない設定でも選択は残る）。 */
  public Set<Long> selectedInjuryLogStoreIds(Long gymId) {
    List<Long> ids = storesOf(gymId).stream().map(Organization::getId).toList();
    return ids.isEmpty() ? Set.of() : new HashSet<>(injuryLogStoreDao.selectEnabledStoreIds(ids));
  }

  /** 会員の所属組織でけがの記録を使っているか。店舗に所属し、その店舗のジムが法務の確認済みで「使う」、かつ店舗が選ばれている場合だけ。 ジムに直接所属している会員・不明な場合は使わない。 */
  public boolean isInjuryLogEnabled(Long organizationId) {
    if (organizationId == null) return false;
    return injuryLogEnabledOrganizationIds(List.of(organizationId)).contains(organizationId);
  }

  /** 指定した組織のうち、けがの記録を使っている店舗のID（担当会員の一覧でまとめて判定する）。 */
  public Set<Long> injuryLogEnabledOrganizationIds(Collection<Long> organizationIds) {
    Set<Long> result = new HashSet<>();
    if (organizationIds == null || organizationIds.isEmpty()) return result;
    Map<Long, Boolean> gymActive = new HashMap<>();
    List<Long> candidates = new ArrayList<>();
    for (Long orgId : new HashSet<>(organizationIds)) {
      if (orgId == null) continue;
      Optional<Organization> org = organizationDao.selectById(orgId);
      if (org.isEmpty() || !OrganizationType.STORE.name().equals(org.get().getType())) continue;
      Long gymId = org.get().getParentOrganizationId();
      if (gymId == null) continue;
      boolean active = gymActive.computeIfAbsent(gymId, id -> getForGym(id).injuryLogActive());
      if (active) candidates.add(orgId);
    }
    if (!candidates.isEmpty()) {
      result.addAll(injuryLogStoreDao.selectEnabledStoreIds(candidates));
    }
    return result;
  }

  private void requireEditable(User actor, Long gymId) {
    boolean editable = listEditableGyms(actor).stream().anyMatch(g -> g.getId().equals(gymId));
    if (!editable) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "このジムの設定を変更する権限がありません");
    }
  }

  private void save(GymSetting setting, boolean exists) {
    if (exists) {
      gymSettingDao.update(setting);
    } else {
      gymSettingDao.insert(setting);
    }
  }
}
