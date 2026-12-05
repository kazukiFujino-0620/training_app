SELECT n.*, NULL AS created_by_name, NULL AS updated_by_name
FROM coaching_notes n
WHERE n.member_user_id = /* memberUserId */0
  AND n.note_type = 'HANDOVER'
  AND n.deleted_at IS NULL
ORDER BY n.id
LIMIT 1
FOR UPDATE
