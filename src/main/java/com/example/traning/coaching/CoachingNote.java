package com.example.traning.coaching;

import java.time.LocalDateTime;
import lombok.Data;
import org.seasar.doma.Column;
import org.seasar.doma.Entity;
import org.seasar.doma.GeneratedValue;
import org.seasar.doma.GenerationType;
import org.seasar.doma.Id;
import org.seasar.doma.Table;

/** 指導メモ（機能見直し-1-#17、Q17-2 A）。普段のメモ（MEMO）と、会員ごとに1つの引き継ぎの注意点（HANDOVER）。 */
@Entity
@Table(name = "coaching_notes")
@Data
public class CoachingNote {

  public static final String MEMO = "MEMO";
  public static final String HANDOVER = "HANDOVER";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "member_user_id")
  private Long memberUserId;

  /** {@link #MEMO} / {@link #HANDOVER}。 */
  @Column(name = "note_type")
  private String noteType;

  @Column(name = "body")
  private String body;

  @Column(name = "created_by")
  private Long createdBy;

  @Column(name = "created_at")
  private LocalDateTime createdAt;

  @Column(name = "updated_by")
  private Long updatedBy;

  @Column(name = "updated_at")
  private LocalDateTime updatedAt;

  @Column(name = "deleted_by")
  private Long deletedBy;

  @Column(name = "deleted_at")
  private LocalDateTime deletedAt;

  /** 書いた人の名前（表示用。usersと結合して取得し、保存はしない）。 */
  @Column(name = "created_by_name", insertable = false, updatable = false)
  private String createdByName;

  /** 最後に編集した人の名前（表示用）。 */
  @Column(name = "updated_by_name", insertable = false, updatable = false)
  private String updatedByName;
}
