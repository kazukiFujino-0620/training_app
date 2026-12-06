-- 機能見直し-1-#17 指導メモとけがの記録

-- けがの記録のジムの設定（要件定義4章）。初期値はすべて「使わない」。
-- システム管理者がジムごとに「法務の確認済み」にするまで、ジム管理者は「使う」にできない。法務の確認を外すと使わない扱い（データは残す）。
ALTER TABLE gym_settings
  ADD COLUMN injury_log_legal_confirmed    TINYINT(1) NOT NULL DEFAULT 0 COMMENT '1=法務の確認済み（システム管理者だけが変更、監査ログに記録）',
  ADD COLUMN injury_log_legal_confirmed_by BIGINT     NULL COMMENT '法務の確認済みにしたシステム管理者（users.id）',
  ADD COLUMN injury_log_legal_confirmed_at DATETIME   NULL COMMENT '法務の確認済みにした日時',
  ADD COLUMN injury_log_enabled            TINYINT(1) NOT NULL DEFAULT 0 COMMENT '1=けがの記録を使う（法務の確認済みのときだけ有効）';

-- けがの記録を使う店舗（ジムで「使う」にしたうえで店舗ごとに選ぶ）。行がある店舗だけ使う。
CREATE TABLE injury_log_stores (
  store_organization_id BIGINT   NOT NULL PRIMARY KEY COMMENT 'organizations.id（type=STORE）',
  enabled_by            BIGINT   NULL COMMENT '使うにしたスタッフ（users.id）',
  created_at            DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 指導メモ（Q17-2 A）。会員ごとに1つの「引き継ぎの注意点」（HANDOVER）と、普段のメモ（MEMO）。
-- 見られるのは今の担当トレーナーと担当範囲の管理者（会員には見せない）。削除は論理削除で、変更は coaching_note_revisions に残す。
CREATE TABLE coaching_notes (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  member_user_id BIGINT        NOT NULL COMMENT '対象の会員（users.id）',
  note_type      VARCHAR(20)   NOT NULL COMMENT 'MEMO(普段のメモ)/HANDOVER(引き継ぎの注意点、会員ごとに1つ)',
  body           VARCHAR(1000) NOT NULL COMMENT '内容（1000文字まで）',
  created_by     BIGINT        NOT NULL COMMENT '書いたスタッフ（users.id）',
  created_at     DATETIME      NOT NULL COMMENT '書いた日時',
  updated_by     BIGINT        NULL COMMENT '最後に編集したスタッフ（users.id）。NULL=未編集',
  updated_at     DATETIME      NULL COMMENT '最後に編集した日時。NULL=未編集',
  deleted_by     BIGINT        NULL COMMENT '削除したスタッフ（users.id）',
  deleted_at     DATETIME      NULL COMMENT '削除した日時（論理削除）',
  INDEX idx_coaching_notes_member (member_user_id, note_type, deleted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE coaching_note_revisions (
  id       BIGINT AUTO_INCREMENT PRIMARY KEY,
  note_id  BIGINT        NOT NULL COMMENT 'coaching_notes.id',
  action   VARCHAR(10)   NOT NULL COMMENT 'CREATE(作成)/UPDATE(編集)/DELETE(削除)',
  body     VARCHAR(1000) NOT NULL COMMENT 'この操作の後の内容（削除は削除前の内容）',
  acted_by BIGINT        NOT NULL COMMENT '操作したスタッフ（users.id）',
  acted_at DATETIME      NOT NULL COMMENT '操作した日時',
  INDEX idx_coaching_note_revisions_note (note_id, acted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- けがの記録（会議の決定: 日付・部位・状況・対応・医師の許可の有無・復帰日。重症度・診断名は持たない）。
-- 状態は保存せず、復帰日が空か今日より後なら「対応中」、過ぎていれば「復帰済み」と表示する。
CREATE TABLE injury_records (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  member_user_id   BIGINT       NOT NULL COMMENT '対象の会員（users.id）',
  injury_date      DATE         NOT NULL COMMENT '日付',
  body_part        VARCHAR(50)  NOT NULL COMMENT '部位（50文字まで）',
  situation        VARCHAR(200) NOT NULL COMMENT '状況（200文字まで）',
  response         VARCHAR(200) NULL COMMENT '対応（任意、200文字まで）',
  doctor_clearance VARCHAR(12)  NOT NULL DEFAULT 'UNCONFIRMED' COMMENT '医師の許可 UNCONFIRMED(未確認)/GRANTED(あり)/NOT_GRANTED(なし)',
  clearance_date   DATE         NULL COMMENT '許可日（医師の許可が「あり」のときだけ）',
  return_date      DATE         NULL COMMENT '復帰日（予定でも可）。NULL=未定',
  created_by       BIGINT       NOT NULL COMMENT '記録したスタッフ（users.id）',
  created_at       DATETIME     NOT NULL COMMENT '記録した日時',
  updated_by       BIGINT       NULL COMMENT '最後に修正したスタッフ（users.id）。NULL=未修正',
  updated_at       DATETIME     NULL COMMENT '最後に修正した日時。NULL=未修正',
  deleted_by       BIGINT       NULL COMMENT '削除したスタッフ（users.id）',
  deleted_at       DATETIME     NULL COMMENT '削除した日時（論理削除）',
  INDEX idx_injury_records_member (member_user_id, deleted_at, injury_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE injury_record_revisions (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  injury_record_id BIGINT       NOT NULL COMMENT 'injury_records.id',
  action           VARCHAR(10)  NOT NULL COMMENT 'CREATE(記録)/UPDATE(修正)/DELETE(削除)',
  injury_date      DATE         NOT NULL,
  body_part        VARCHAR(50)  NOT NULL,
  situation        VARCHAR(200) NOT NULL,
  response         VARCHAR(200) NULL,
  doctor_clearance VARCHAR(12)  NOT NULL,
  clearance_date   DATE         NULL,
  return_date      DATE         NULL,
  acted_by         BIGINT       NOT NULL COMMENT '操作したスタッフ（users.id）',
  acted_at         DATETIME     NOT NULL COMMENT '操作した日時',
  INDEX idx_injury_record_revisions_record (injury_record_id, acted_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
