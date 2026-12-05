package com.example.traning.organization;

import java.time.LocalDateTime;
import lombok.Data;
import org.seasar.doma.Column;
import org.seasar.doma.Entity;
import org.seasar.doma.Id;
import org.seasar.doma.Table;

/** ジムごとの設定（機能見直し-1-#15 Q15-2）。行が無いジムは全項目が初期値として扱う（{@link GymSettingService}）。 */
@Entity
@Table(name = "gym_settings")
@Data
public class GymSetting {

  /** organizations.id（type=GYM）。 */
  @Id
  @Column(name = "organization_id")
  private Long organizationId;

  /** 店舗管理者・ジム管理者が会員の健康に関わる情報を見られるか。初期値は見られない。 */
  @Column(name = "staff_health_info_visible")
  private Boolean staffHealthInfoVisible = false;

  /** けがの記録（機能見直し-1-#17）: システム管理者が法務の確認済みにしたか。済むまでジム管理者は「使う」にできない。 */
  @Column(name = "injury_log_legal_confirmed")
  private Boolean injuryLogLegalConfirmed = false;

  @Column(name = "injury_log_legal_confirmed_by")
  private Long injuryLogLegalConfirmedBy;

  @Column(name = "injury_log_legal_confirmed_at")
  private LocalDateTime injuryLogLegalConfirmedAt;

  /** けがの記録を使うか（初期値: 使わない）。法務の確認済みのときだけ有効。使う店舗は {@code injury_log_stores}。 */
  @Column(name = "injury_log_enabled")
  private Boolean injuryLogEnabled = false;

  /** 法務の確認済みで「使う」になっているか。 */
  public boolean injuryLogActive() {
    return Boolean.TRUE.equals(injuryLogLegalConfirmed) && Boolean.TRUE.equals(injuryLogEnabled);
  }

  @Column(name = "updated_by")
  private Long updatedBy;

  @Column(name = "updated_at", insertable = false, updatable = false)
  private LocalDateTime updatedAt;
}
