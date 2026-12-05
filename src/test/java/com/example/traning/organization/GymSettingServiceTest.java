package com.example.traning.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.traning.user.User;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

/** 機能見直し-1-#15 Q15-2: ジムの設定（初期値・ジムの解決・変更できる人）を検証する。 */
@ExtendWith(MockitoExtension.class)
class GymSettingServiceTest {

  @Mock private GymSettingDao gymSettingDao;
  @Mock private OrganizationDao organizationDao;
  @Mock private InjuryLogStoreDao injuryLogStoreDao;

  private GymSettingService service;

  private static Organization org(long id, String type, Long parentId) {
    Organization o = new Organization();
    o.setId(id);
    o.setType(type);
    o.setParentOrganizationId(parentId);
    return o;
  }

  private final Organization gym1 = org(1L, "GYM", null);
  private final Organization gym2 = org(2L, "GYM", null);
  private final Organization store10 = org(10L, "STORE", 1L);

  @BeforeEach
  void setUp() {
    service = new GymSettingService(gymSettingDao, organizationDao, injuryLogStoreDao);
    lenient().when(organizationDao.selectById(1L)).thenReturn(Optional.of(gym1));
    lenient().when(organizationDao.selectById(2L)).thenReturn(Optional.of(gym2));
    lenient().when(organizationDao.selectById(10L)).thenReturn(Optional.of(store10));
    lenient().when(organizationDao.selectById(0L)).thenReturn(Optional.of(org(0L, "ALL", null)));
  }

  private static User user(int id, String role, Long organizationId) {
    return User.builder().userId(id).role(role).organizationId(organizationId).build();
  }

  @Test
  void resolveGymId_店舗は親のジム_ジムはそれ自身_ALLや不明は空() {
    assertThat(service.resolveGymId(10L)).contains(1L);
    assertThat(service.resolveGymId(1L)).contains(1L);
    assertThat(service.resolveGymId(0L)).isEmpty();
    assertThat(service.resolveGymId(null)).isEmpty();
  }

  @Test
  void 設定の行が無いジムは初期値の見られない() {
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.empty());
    assertThat(service.isStaffHealthInfoVisible(10L)).isFalse();
  }

  @Test
  void 設定が見られるならその店舗の会員について見られる() {
    GymSetting setting = new GymSetting();
    setting.setOrganizationId(1L);
    setting.setStaffHealthInfoVisible(true);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(setting));
    assertThat(service.isStaffHealthInfoVisible(10L)).isTrue();
  }

  @Test
  void ジムが解決できない組織は見られない() {
    assertThat(service.isStaffHealthInfoVisible(0L)).isFalse();
    verify(gymSettingDao, never()).selectByOrganizationId(any());
  }

  @Test
  void ジム管理者は自分のジムの設定を新規保存できる() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.empty());

    service.updateStaffHealthInfoVisible(orgAdmin, 1L, true);

    ArgumentCaptor<GymSetting> captor = ArgumentCaptor.forClass(GymSetting.class);
    verify(gymSettingDao).insert(captor.capture());
    assertThat(captor.getValue().getOrganizationId()).isEqualTo(1L);
    assertThat(captor.getValue().getStaffHealthInfoVisible()).isTrue();
    assertThat(captor.getValue().getUpdatedBy()).isEqualTo(3L);
  }

  @Test
  void ジム管理者は既存の設定を更新できる() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    GymSetting existing = new GymSetting();
    existing.setOrganizationId(1L);
    existing.setStaffHealthInfoVisible(true);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(existing));

    service.updateStaffHealthInfoVisible(orgAdmin, 1L, false);

    verify(gymSettingDao).update(existing);
    assertThat(existing.getStaffHealthInfoVisible()).isFalse();
  }

  @Test
  void ジム管理者は他のジムの設定を変えられない() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    assertThatThrownBy(() -> service.updateStaffHealthInfoVisible(orgAdmin, 2L, true))
        .isInstanceOf(ResponseStatusException.class);
    verify(gymSettingDao, never()).insert(any());
    verify(gymSettingDao, never()).update(any());
  }

  @Test
  void 店舗管理者とトレーナーと会員は設定を変えられない() {
    for (String role : List.of("ROLE_STORE_ADMIN", "ROLE_TRAINER", "ROLE_USER")) {
      User actor = user(5, role, 10L);
      assertThat(service.listEditableGyms(actor)).isEmpty();
      assertThatThrownBy(() -> service.updateStaffHealthInfoVisible(actor, 1L, true))
          .isInstanceOf(ResponseStatusException.class);
    }
    verify(gymSettingDao, never()).insert(any());
    verify(gymSettingDao, never()).update(any());
  }

  @Test
  void システム管理者は全ジムを変えられる() {
    when(organizationDao.selectAll()).thenReturn(List.of(gym1, gym2, store10));
    User admin = user(4, "ROLE_ADMIN", 1L);
    assertThat(service.listEditableGyms(admin)).containsExactly(gym1, gym2);
    when(gymSettingDao.selectByOrganizationId(2L)).thenReturn(Optional.empty());

    service.updateStaffHealthInfoVisible(admin, 2L, true);

    verify(gymSettingDao).insert(any(GymSetting.class));
  }

  @Test
  void 新しいGymSettingの初期値は見られない() {
    assertThat(new GymSetting().getStaffHealthInfoVisible()).isFalse();
  }

  // ===================== 機能見直し-1-#17 けがの記録 =====================

  private final Organization store11 = org(11L, "STORE", 1L);
  private final Organization store20 = org(20L, "STORE", 2L);

  private GymSetting setting(long gymId, boolean legal, boolean enabled) {
    GymSetting s = new GymSetting();
    s.setOrganizationId(gymId);
    s.setInjuryLogLegalConfirmed(legal);
    s.setInjuryLogEnabled(enabled);
    return s;
  }

  @Test
  void けがの記録の初期値は法務の確認前で使わない() {
    GymSetting s = new GymSetting();
    assertThat(s.getInjuryLogLegalConfirmed()).isFalse();
    assertThat(s.getInjuryLogEnabled()).isFalse();
    assertThat(s.injuryLogActive()).isFalse();
  }

  @Test
  void 法務の確認前はジム管理者がけがの記録を使うにできず何も保存しない() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.updateSettings(orgAdmin, 1L, false, true, List.of(10L)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage(GymSettingService.INJURY_LOG_LOCKED_MESSAGE);
    verify(gymSettingDao, never()).insert(any());
    verify(gymSettingDao, never()).update(any());
    verify(injuryLogStoreDao, never()).insertIgnore(any(), any());
  }

  @Test
  void 法務の確認済みならジム管理者が使うにして選んだ店舗だけを使う店舗にする() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    GymSetting existing = setting(1L, true, false);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(existing));
    when(organizationDao.selectByParentOrganizationId(1L)).thenReturn(List.of(store10, store11));

    service.updateSettings(orgAdmin, 1L, false, true, List.of(11L));

    verify(gymSettingDao).update(existing);
    assertThat(existing.getInjuryLogEnabled()).isTrue();
    org.mockito.InOrder order = org.mockito.Mockito.inOrder(injuryLogStoreDao);
    order.verify(injuryLogStoreDao).deleteByStoreIds(List.of(10L, 11L));
    order.verify(injuryLogStoreDao).insertIgnore(11L, 3L);
    verify(injuryLogStoreDao, never()).insertIgnore(org.mockito.ArgumentMatchers.eq(10L), any());
  }

  @Test
  void 使うで店舗を1つも選ばない場合と他のジムの店舗を選んだ場合は保存しない() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    when(gymSettingDao.selectByOrganizationId(1L))
        .thenReturn(Optional.of(setting(1L, true, false)));
    when(organizationDao.selectByParentOrganizationId(1L)).thenReturn(List.of(store10, store11));

    assertThatThrownBy(() -> service.updateSettings(orgAdmin, 1L, false, true, List.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("けがの記録を使う店舗を1つ以上選んでください。");
    assertThatThrownBy(() -> service.updateSettings(orgAdmin, 1L, false, true, List.of(20L)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("このジムの店舗だけを選んでください。");
    verify(gymSettingDao, never()).update(any());
    verify(injuryLogStoreDao, never()).deleteByStoreIds(any());
  }

  @Test
  void 使わないにすると店舗の選択は残し記録も消さない() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    GymSetting existing = setting(1L, true, true);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(existing));

    service.updateSettings(orgAdmin, 1L, false, false, null);

    assertThat(existing.getInjuryLogEnabled()).isFalse();
    verify(injuryLogStoreDao, never()).deleteByStoreIds(any());
    verify(injuryLogStoreDao, never()).insertIgnore(any(), any());
  }

  @Test
  void けがの記録の項目を送らない保存では使う使わないを変えない() {
    User orgAdmin = user(3, "ROLE_ORG_ADMIN", 1L);
    GymSetting existing = setting(1L, true, true);
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(existing));

    service.updateSettings(orgAdmin, 1L, true, null, null);

    assertThat(existing.getInjuryLogEnabled()).isTrue();
    assertThat(existing.getStaffHealthInfoVisible()).isTrue();
  }

  @Test
  void 法務の確認はシステム管理者だけが変えられる() {
    when(organizationDao.selectAll()).thenReturn(List.of(gym1, gym2));
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.empty());
    User admin = user(4, "ROLE_ADMIN", null);
    java.time.LocalDateTime now = java.time.LocalDateTime.of(2026, 12, 5, 10, 0);

    service.updateInjuryLogLegalConfirmed(admin, 1L, true, now);

    ArgumentCaptor<GymSetting> captor = ArgumentCaptor.forClass(GymSetting.class);
    verify(gymSettingDao).insert(captor.capture());
    assertThat(captor.getValue().getInjuryLogLegalConfirmed()).isTrue();
    assertThat(captor.getValue().getInjuryLogLegalConfirmedBy()).isEqualTo(4L);
    assertThat(captor.getValue().getInjuryLogLegalConfirmedAt()).isEqualTo(now);
    assertThat(captor.getValue().getInjuryLogEnabled()).isFalse();

    for (String role : List.of("ROLE_ORG_ADMIN", "ROLE_STORE_ADMIN", "ROLE_TRAINER")) {
      assertThatThrownBy(
              () -> service.updateInjuryLogLegalConfirmed(user(3, role, 1L), 1L, true, now))
          .isInstanceOf(ResponseStatusException.class);
    }
    verify(gymSettingDao, never()).update(any());
  }

  @Test
  void 法務の確認を外すと使う設定のままでも使わない扱いになる() {
    GymSetting existing = setting(1L, true, true);
    assertThat(existing.injuryLogActive()).isTrue();
    when(organizationDao.selectAll()).thenReturn(List.of(gym1));
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(existing));

    service.updateInjuryLogLegalConfirmed(user(4, "ROLE_ADMIN", null), 1L, false, null);

    assertThat(existing.getInjuryLogLegalConfirmed()).isFalse();
    assertThat(existing.getInjuryLogLegalConfirmedBy()).isNull();
    assertThat(existing.injuryLogActive()).isFalse();
  }

  @Test
  void 会員の店舗でけがの記録を使うかは法務の確認と使うと店舗の選択がそろったときだけ() {
    lenient().when(organizationDao.selectById(11L)).thenReturn(Optional.of(store11));
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(setting(1L, true, true)));
    when(injuryLogStoreDao.selectEnabledStoreIds(List.of(10L))).thenReturn(List.of(10L));
    assertThat(service.isInjuryLogEnabled(10L)).isTrue();

    when(injuryLogStoreDao.selectEnabledStoreIds(List.of(11L))).thenReturn(List.of());
    assertThat(service.isInjuryLogEnabled(11L)).isFalse();
  }

  @Test
  void ジムで使わない法務の確認前ジム直属不明はけがの記録を使わない() {
    when(gymSettingDao.selectByOrganizationId(1L))
        .thenReturn(Optional.of(setting(1L, false, true)));
    assertThat(service.isInjuryLogEnabled(10L)).isFalse();
    when(gymSettingDao.selectByOrganizationId(1L))
        .thenReturn(Optional.of(setting(1L, true, false)));
    assertThat(service.isInjuryLogEnabled(10L)).isFalse();
    // ジムに直接所属・不明
    assertThat(service.isInjuryLogEnabled(1L)).isFalse();
    assertThat(service.isInjuryLogEnabled(null)).isFalse();
    verify(injuryLogStoreDao, never()).selectEnabledStoreIds(any());
  }

  @Test
  void 複数の会員の店舗をまとめて判定しジムの設定は1回だけ読む() {
    lenient().when(organizationDao.selectById(11L)).thenReturn(Optional.of(store11));
    lenient().when(organizationDao.selectById(20L)).thenReturn(Optional.of(store20));
    when(gymSettingDao.selectByOrganizationId(1L)).thenReturn(Optional.of(setting(1L, true, true)));
    when(gymSettingDao.selectByOrganizationId(2L)).thenReturn(Optional.empty());
    when(injuryLogStoreDao.selectEnabledStoreIds(any())).thenReturn(List.of(11L));

    assertThat(service.injuryLogEnabledOrganizationIds(List.of(10L, 11L, 20L, 11L)))
        .containsExactly(11L);
    verify(gymSettingDao, org.mockito.Mockito.times(1)).selectByOrganizationId(1L);
  }
}
