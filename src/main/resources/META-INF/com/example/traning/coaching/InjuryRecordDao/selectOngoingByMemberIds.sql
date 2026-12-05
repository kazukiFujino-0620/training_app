SELECT * FROM injury_records
WHERE member_user_id IN /* memberIds */(0)
  AND deleted_at IS NULL
  AND (return_date IS NULL OR return_date > /* today */'2026-01-01')
ORDER BY member_user_id, injury_date DESC, id DESC
