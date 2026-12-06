package com.example.traning.coaching;

import java.time.LocalDateTime;
import lombok.Data;
import org.seasar.doma.Column;
import org.seasar.doma.Entity;
import org.seasar.doma.GeneratedValue;
import org.seasar.doma.GenerationType;
import org.seasar.doma.Id;
import org.seasar.doma.Table;

/** 指導メモの変更の履歴（作成・編集・削除のたびに1行）。 */
@Entity
@Table(name = "coaching_note_revisions")
@Data
public class CoachingNoteRevision {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "note_id")
  private Long noteId;

  /** {@link RevisionAction}の名前。 */
  @Column(name = "action")
  private String action;

  @Column(name = "body")
  private String body;

  @Column(name = "acted_by")
  private Long actedBy;

  @Column(name = "acted_at")
  private LocalDateTime actedAt;

  /** 操作した人の名前（表示用）。 */
  @Column(name = "acted_by_name", insertable = false, updatable = false)
  private String actedByName;
}
