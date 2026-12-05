SELECT * FROM injury_records
WHERE member_user_id = /* memberUserId */0
  AND deleted_at IS NULL
ORDER BY injury_date DESC, id DESC
